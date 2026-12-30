/**
 * trading-trend.js
 * 일봉 추세 전략(DAILY_TREND) 판단 카드 — ADR stock/observability/0006.
 *
 * 화면이 답해야 하는 질문: 봇이 지금 무엇을 들고 있고 왜 그런가, 다음 판정은 언제인가,
 * 시작 이후 성과가 그냥 사서 들고 있기(buy & hold)보다 나은가, PAPER 검증 기준을 지키고 있는가.
 *
 * Requires: LightweightCharts, trading-globals.js
 * 시세·잔고를 부르는 API 라 60초보다 자주 갱신하지 않는다.
 */
(function () {
    'use strict';

    const INTERVAL = 60000;
    const KST_SHIFT = 9 * 3600;   // Lightweight Charts 축은 UTC 로 그린다 → 한국 시각으로 보이게 민다
    let curveChart, dailyChart;
    let curveDrawn = false, dailyDrawn = false;
    let lastPerf = null;

    document.addEventListener('DOMContentLoaded', async () => {
        const root = document.getElementById('trend-root');
        if (!root) return;
        const s = await TradingFetch.json('/api/trading/bot/status').catch(() => null);
        if (!s || s.strategy !== 'DAILY_TREND') return;

        document.querySelectorAll('.tr-tab').forEach(btn => btn.addEventListener('click', () => switchTab(btn.dataset.tab)));
        await refresh();
        setInterval(refresh, INTERVAL);
        window.addEventListener('resize', resizeCharts);
    });

    async function refresh() {
        const [status, perf] = await Promise.all([
            TradingFetch.json('/api/trading/trend/status').catch(e => { console.error('trend status', e); return null; }),
            TradingFetch.json('/api/trading/trend/performance').catch(e => { console.error('trend perf', e); return null; })
        ]);
        if (status) renderStatus(status);
        if (perf) {
            lastPerf = perf;
            renderPerformance(perf);
            drawCurve(perf);
        }
        if (!dailyDrawn && document.getElementById('tr-chart-daily')?.style.display !== 'none') {
            loadDaily();
        }
    }

    // ==================== 상태 · 다섯 몫 ====================

    function renderStatus(s) {
        const c = s.capital || {};
        setText('tr-capital', krw(c.botCapital));
        const sub = [];
        if (c.botPositionsValue != null) sub.push('보유 평가 ' + krw(c.botPositionsValue));
        if (c.longTermCoinValue != null && Number(c.longTermCoinValue) > 0) {
            sub.push('장기 보유분 ' + krw(c.longTermCoinValue) + ' (봇 제외)');
        }
        if (c.accountTotal != null) sub.push('계좌 전체 ' + krw(c.accountTotal));
        setText('tr-capital-sub', sub.join(' · '));

        setText('tr-exposure', c.exposurePercent != null ? Number(c.exposurePercent).toFixed(1) + '%' : '-');
        const held = (s.sleeves || []).filter(x => x.positionId != null).length;
        setText('tr-exposure-sub', `${held}/${(s.sleeves || []).length} 몫 보유 · 최대 ${c.maxExposurePercent ?? '-'}%`);

        const first = (s.sleeves || [])[0];
        setText('tr-basis', first && first.basisDate
            ? `${mdLabel(first.basisDate)} 종가 ${num(first.close)} 기준 · 현재가 ${num(c.currentPrice)}`
            : '');

        const tbody = document.getElementById('tr-sleeves');
        if (tbody) {
            tbody.innerHTML = (s.sleeves || []).map(sleeveRow).join('')
                || '<tr><td colspan="6" class="py-3 text-gray-500">일봉 데이터 없음</td></tr>';
        }

        const v = s.verification;
        if (v) {
            setText('tr-ver-day', `${v.day}일째 / ${v.totalDays}일 (${mdLabel(v.startDate)} ~ ${mdLabel(v.endDate)})`);
            const g = document.getElementById('tr-ver-gauge');
            if (g) g.style.width = Math.min(100, v.day / Math.max(1, v.totalDays) * 100).toFixed(1) + '%';
            const miss = v.missingDecisionDays || [];
            document.getElementById('tr-ver-missing').innerHTML = miss.length === 0
                ? `<span class="positive">0일</span> <span class="tr-mini">(판정 ${v.decisionDays}일)</span>`
                : `<span class="negative">${miss.length}일</span> <span class="tr-mini">${miss.slice(-5).map(mdLabel).join(', ')}</span>`;
            const gap = v.averageFillGapPercent;
            document.getElementById('tr-ver-fill').innerHTML = gap == null
                ? '<span class="tr-mini">체결 없음</span>'
                : `<span class="${Math.abs(gap) <= 0.1 ? 'positive' : 'negative'}">${Number(gap).toFixed(3)}%</span> <span class="tr-mini">(${v.fillSamples}건)</span>`;
        }
    }

    function sleeveRow(x) {
        const chip = x.state === 'BULL'
            ? '<span class="tr-chip tr-chip--hold">보유 · 추세 위</span>'
            : x.state === 'BEAR'
                ? '<span class="tr-chip tr-chip--cash">현금 · 추세 아래</span>'
                : '<span class="tr-chip tr-chip--unknown">판정 대기</span>';
        const dist = x.distancePercent != null
            ? `<span class="${x.distancePercent >= 0 ? 'positive' : 'negative'}">${signed(Number(x.distancePercent).toFixed(2))}%</span>` : '-';
        const band = x.upper != null ? `${num(x.lower)} ~ ${num(x.upper)}` : '-';
        let pos = '<span class="tr-mini">-</span>';
        if (x.positionId != null) {
            const cls = (x.unrealizedPnl ?? 0) >= 0 ? 'positive' : 'negative';
            pos = `<span class="${cls}">${signed(num(x.unrealizedPnl))}</span>`
                + ` <span class="tr-mini">${x.unrealizedPercent != null ? signed(Number(x.unrealizedPercent).toFixed(2)) + '%' : ''}`
                + `${x.openedAt ? ' · ' + mdLabel(x.openedAt.substring(0, 10)) + ' 매수' : ''}</span>`;
        }
        // 다음 판정에서 무엇이 일어날지: 보유 중인데 하단 밴드 아래로 마감하면 매도, 현금인데 상단 위로 마감하면 매수
        let hint = '';
        if (x.upper != null && x.close != null) {
            hint = x.positionId != null
                ? `<div class="tr-mini">종가 ${num(x.lower)} 아래면 매도</div>`
                : `<div class="tr-mini">종가 ${num(x.upper)} 위면 매수</div>`;
        }
        return `<tr class="border-t border-gray-700">
            <td class="py-1.5 font-medium">MA${x.maDays}</td>
            <td class="py-1.5 text-right">${num(x.movingAverage)}</td>
            <td class="py-1.5 text-right">${dist}</td>
            <td class="py-1.5 text-right tr-mini">${band}</td>
            <td class="py-1.5 pl-3">${chip}${hint}</td>
            <td class="py-1.5 text-right">${pos}</td>
        </tr>`;
    }

    // ==================== 성과 ====================

    function renderPerformance(p) {
        const sum = p.closed || {};
        const realized = Number(sum.totalPnl || 0);
        const unreal = Number(p.unrealizedPnl || 0);
        const total = realized + unreal;
        document.getElementById('tr-total-pnl').innerHTML = pnl(total);
        const cap = Number(p.botCapital || 0);
        const pct = cap > 0 ? total / cap * 100 : null;
        const bh = (p.buyAndHoldPercent || []).slice(-1)[0];
        setText('tr-total-pnl-sub',
            `${mdLabel(p.since)} 이후 · 실현 ${signed(num(realized))} · 평가 ${signed(num(unreal))}`
            + (pct != null ? ` · 자본 대비 ${signed(pct.toFixed(2))}%` : '')
            + (bh ? ` · 그냥 보유 ${signed(Number(bh.value).toFixed(2))}%` : ''));
        document.getElementById('tr-unrealized').innerHTML = pnl(unreal);
        setText('tr-unrealized-sub', '현재가로 지금 판다면');

        const stats = document.getElementById('tr-stats');
        if (stats) {
            const pf = sum.profitFactor == null ? (sum.trades ? '손실 없음' : '-') : Number(sum.profitFactor).toFixed(2);
            stats.innerHTML = [
                ['종료 거래', `${sum.trades || 0}건 (${sum.wins || 0}승 ${sum.losses || 0}패)`],
                ['승률', sum.trades ? Number(sum.winRatePercent).toFixed(1) + '%' : '-'],
                ['거래당 기대손익', sum.trades ? signed(Number(sum.expectancyPercent).toFixed(2)) + '%' : '-'],
                ['손익비 (PF)', pf],
                ['최대 낙폭', sum.trades ? num(sum.maxDrawdown) + '원' : '-'],
                ['최대 연속 손실', (sum.maxConsecutiveLosses || 0) + '회'],
                ['수수료·비용', num(sum.totalCost) + '원'],
                ['평균 이익 / 손실', sum.trades ? `${num(sum.averageWin)} / ${num(sum.averageLoss)}` : '-'],
            ].map(([k, v]) => `<div class="tr-kv"><div class="stat-label">${k}</div><div class="font-medium">${v}</div></div>`).join('');
        }
    }

    function drawCurve(p) {
        const el = document.getElementById('tr-chart-curve');
        if (!el || typeof LightweightCharts === 'undefined' || el.style.display === 'none') return;
        if (!curveChart) {
            curveChart = LightweightCharts.createChart(el, chartOptions(el, 320));
            curveChart.strategy = curveChart.addLineSeries({ color: '#60a5fa', lineWidth: 2, title: '봇 (자본 대비 %)' });
            curveChart.bh = curveChart.addLineSeries({ color: '#9ca3af', lineWidth: 1, lineStyle: 2, title: '그냥 보유 %' });
            curveChart.expo = curveChart.addHistogramSeries({ color: 'rgba(52,211,153,0.25)', priceScaleId: 'expo', title: '비중 %' });
            curveChart.priceScale('expo').applyOptions({ scaleMargins: { top: 0.8, bottom: 0 } });
        }
        const cap = Number(p.botCapital || 0);
        const start = toSec(p.since + 'T00:00:00+09:00');
        const pts = [{ time: start, value: 0 }];
        ((p.closed && p.closed.curve) || []).forEach(c => {
            if (cap > 0) pts.push({ time: toSec(c.time), value: Number(c.cumulativePnl) / cap * 100 });
        });
        const last = pts[pts.length - 1].value;
        const nowSec = Math.floor(Date.now() / 1000) + KST_SHIFT;
        if (cap > 0) pts.push({ time: nowSec, value: last + Number(p.unrealizedPnl || 0) / cap * 100 });
        curveChart.strategy.setData(dedupe(pts));
        curveChart.bh.setData(dedupe([{ time: start, value: 0 },
            ...(p.buyAndHoldPercent || []).map(v => ({ time: toSec(v.time), value: Number(v.value) }))]));
        curveChart.expo.setData(dedupe((p.exposurePercent || []).map(v => ({ time: toSec(v.time), value: Number(v.value) }))));
        if (!curveDrawn) { curveChart.timeScale().fitContent(); curveDrawn = true; }
        setText('tr-chart-legend', '파랑 = 봇 누적 손익(평가 포함), 회색 점선 = 시작일에 사서 들고 있었다면, 초록 막대 = 그날 코인 비중');
    }

    async function loadDaily() {
        const el = document.getElementById('tr-chart-daily');
        if (!el || typeof LightweightCharts === 'undefined') return;
        const data = await TradingFetch.json('/api/trading/trend/chart?days=120').catch(() => null);
        if (!data) return;
        if (!dailyChart) {
            dailyChart = LightweightCharts.createChart(el, chartOptions(el, 360));
            dailyChart.candles = dailyChart.addCandlestickSeries({
                upColor: '#34d399', downColor: '#f87171', borderVisible: false,
                wickUpColor: '#34d399', wickDownColor: '#f87171'
            });
            dailyChart.mas = {};
        }
        dailyChart.candles.setData(data.bars.map(b => ({
            time: b.date, open: +b.open, high: +b.high, low: +b.low, close: +b.close
        })));
        const colors = ['#fbbf24', '#f472b6', '#a78bfa', '#60a5fa', '#94a3b8'];
        Object.entries(data.movingAverages || {}).forEach(([ma, pts], i) => {
            if (!dailyChart.mas[ma]) {
                dailyChart.mas[ma] = dailyChart.addLineSeries({ color: colors[i % colors.length], lineWidth: 1, title: 'MA' + ma,
                    priceLineVisible: false, lastValueVisible: false });
            }
            dailyChart.mas[ma].setData(pts.map(p => ({ time: p.date, value: +p.value })));
        });
        const firstBar = data.bars.length ? data.bars[0].date : null;
        dailyChart.candles.setMarkers((data.markers || [])
            .filter(m => !firstBar || m.date >= firstBar)
            .map(m => ({
                time: m.date,
                position: m.side === 'BUY' ? 'belowBar' : 'aboveBar',
                color: m.side === 'BUY' ? '#34d399' : '#f87171',
                shape: m.side === 'BUY' ? 'arrowUp' : 'arrowDown',
                text: (m.side === 'BUY' ? '매수 ' : '매도 ') + 'MA' + m.maDays
            })));
        dailyChart.timeScale().fitContent();
        dailyDrawn = true;
        setText('tr-chart-legend', '일봉(한국 시각 기준 하루) · 노랑~회색 = MA20~60 · 화살표 = 봇 매수·매도');
    }

    function switchTab(tab) {
        document.querySelectorAll('.tr-tab').forEach(b => b.classList.toggle('tr-tab--active', b.dataset.tab === tab));
        document.getElementById('tr-chart-curve').style.display = tab === 'curve' ? '' : 'none';
        document.getElementById('tr-chart-daily').style.display = tab === 'daily' ? '' : 'none';
        if (tab === 'daily') {
            loadDaily();
        } else if (lastPerf) {
            drawCurve(lastPerf);
        }
        resizeCharts();
    }

    function resizeCharts() {
        [[curveChart, 'tr-chart-curve'], [dailyChart, 'tr-chart-daily']].forEach(([c, id]) => {
            const w = document.getElementById(id)?.clientWidth;
            if (c && w) c.applyOptions({ width: w });
        });
    }

    function chartOptions(el, h) {
        return {
            width: el.clientWidth, height: h,
            layout: { backgroundColor: 'transparent', textColor: '#9aa8bc' },
            grid: { vertLines: { color: 'rgba(148,163,184,0.08)' }, horzLines: { color: 'rgba(148,163,184,0.08)' } },
            rightPriceScale: { borderVisible: false },
            timeScale: { borderVisible: false, timeVisible: false }
        };
    }

    // ==================== 유틸 ====================

    /** ISO 시각 → 차트용 초 (한국 시각 벽시계로 보이도록 +9h) */
    function toSec(iso) { return Math.floor(new Date(iso).getTime() / 1000) + KST_SHIFT; }
    function dedupe(pts) {
        const m = new Map();
        pts.filter(p => p.value != null && !isNaN(p.value)).forEach(p => m.set(p.time, p));
        return [...m.values()].sort((a, b) => a.time - b.time);
    }
    function mdLabel(d) {
        if (!d) return '-';
        const [y, m, day] = String(d).substring(0, 10).split('-').map(Number);
        const dt = new Date(Date.UTC(y, m - 1, day));
        return `${m}/${day}(${'일월화수목금토'[dt.getUTCDay()]})`;
    }
    function num(v) { return v == null ? '-' : Math.round(Number(v)).toLocaleString('ko-KR'); }
    function krw(v) { return v == null ? '-' : num(v) + '원'; }
    function signed(v) { const s = String(v); return s.startsWith('-') ? s : '+' + s; }
    function pnl(v) {
        const n = Number(v || 0);
        return `<span class="${n >= 0 ? 'positive' : 'negative'}">${signed(num(n))}원</span>`;
    }
    function setText(id, t) { const el = document.getElementById(id); if (el) el.textContent = t; }
})();
