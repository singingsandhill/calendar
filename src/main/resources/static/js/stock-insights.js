/**
 * stock-insights.js — 주식 대시보드 판단 카드 (ADR stock/observability/0006).
 *
 * 화면이 답해야 하는 질문: 지금 어떤 규칙으로 돌고 있나, 오늘 거래가 없으면 마지막 거래일엔 무슨 일이 있었나,
 * 현행 규칙 이후 성과가 채택 기준(100건·20거래일·거래당 +0.2%·PF 1.3·앞뒤 절반 플러스)에 얼마나 다가갔나,
 * 리플레이 재료(분봉)는 얼마나 모였나.
 *
 * 성과·분봉 API 는 DB 조회라 60초보다 자주 부르지 않는다. 시각은 모두 서버가 +09:00 을 붙여 준다.
 */
(function () {
    'use strict';

    const INTERVAL = 60000;
    const KST_SHIFT = 9 * 3600;   // Lightweight Charts 축은 UTC 로 그린다 → 한국 시각으로 보이게 민다
    let range = 'rule';
    let curveChart = null;
    let replayCurve = null;
    let lastPerf = null;

    document.addEventListener('DOMContentLoaded', () => {
        if (!document.getElementById('ins-perf')) return;
        document.querySelectorAll('#ins-perf .tr-tab').forEach(b => b.addEventListener('click', () => {
            range = b.dataset.range;
            document.querySelectorAll('#ins-perf .tr-tab').forEach(x => x.classList.toggle('tr-tab--active', x === b));
            replayCurve = null;
            loadPerformance();
        }));
        document.getElementById('ins-replay-btn')?.addEventListener('click', runReplay);
        document.getElementById('ins-bf-btn')?.addEventListener('click', startBackfill);
        document.getElementById('ins-lastday-body')?.addEventListener('click', onTradeClick);
        initBackfillDates();
        refresh();
        setInterval(refresh, INTERVAL);
        window.addEventListener('resize', () => {
            const w = document.getElementById('ins-curve')?.clientWidth;
            if (curveChart && w) curveChart.applyOptions({ width: w });
        });
    });

    function refresh() {
        loadStatus();
        loadPerformance();
        loadLastDay();
        loadBars();
    }

    // ==================== 상태 줄 ====================

    async function loadStatus() {
        const [s, coin] = await Promise.all([
            getJson('/api/stock/bot/status'),
            getJson('/api/trading/bot/status')
        ]);
        if (s) {
            const el = document.getElementById('ins-mode');
            if (el) {
                el.textContent = s.mode === 'LIVE' ? 'LIVE 실거래' : (s.mode || '-') + ' 모의 매매';
                el.className = 'badge ' + (s.mode === 'LIVE' ? 'badge-critical' : 'badge-warning');
            }
        }
        if (coin) {
            setText('ins-other', !coin.running ? '정지' : coin.recoveryMode ? '보호 모드 · Start 필요' : coin.paused ? '일시정지' : '가동'
                + (coin.mode ? ' · ' + coin.mode : ''));
        }
    }

    // ==================== 성과 ====================

    async function loadPerformance() {
        const url = range === 'all'
            ? '/api/stock/performance?from=' + isoDate(addDays(new Date(), -365)) + '&to=' + isoDate(new Date())
            : '/api/stock/performance';
        const p = await getJson(url);
        if (!p) return;
        lastPerf = p;
        // 상태 줄은 보고 있는 구간과 무관하게 오늘 적용 중인 규칙
        const today = isoDate(new Date());
        const rule = (p.ruleVersions || []).filter(r => r.effectiveFrom <= today).pop() || p.rule;
        setText('ins-rule', rule ? '현행 규칙: ' + rule.label : '규칙 정보 없음');
        setText('ins-rule-sub', rule ? `${md(rule.effectiveFrom)}부터 적용 (ADR ${rule.adrs})` : '');
        setText('ins-perf-range', `${md(p.from)} ~ ${md(p.to)} · 거래일 ${p.tradingDays}일`);

        const s = p.stats;
        const pf = s.profitFactor == null ? (s.trades ? '손실 없음' : '-') : Number(s.profitFactor).toFixed(2);
        document.getElementById('ins-perf-stats').innerHTML = [
            ['누적 실현손익 (비용 차감)', `<span class="${cls(s.totalPnl)}">${signedKrw(s.totalPnl)}</span>`],
            ['거래 · 승률', `${s.trades}건 · ${s.trades ? Number(s.winRatePercent).toFixed(1) + '%' : '-'}`],
            ['거래당 기대손익', s.trades ? `<span class="${cls(s.expectancyPercent)}">${signed(Number(s.expectancyPercent).toFixed(2))}%</span>` : '-'],
            ['손익비 (PF)', pf],
            ['최대 낙폭', s.trades ? krw(s.maxDrawdown) : '-'],
            ['최대 연속 손실', s.maxConsecutiveLosses + '회'],
            ['비용 합계 (수수료·세금)', krw(s.totalCost)],
            ['평균 이익 / 손실', s.trades ? `${krw(s.averageWin)} / ${krw(s.averageLoss)}` : '-'],
        ].map(([k, v]) => `<div class="tr-kv"><div class="stat-label">${k}</div><div class="font-medium">${v}</div></div>`).join('');

        const t = p.targets;
        const item = (ok, label, now) => `<div class="tr-kv"><div class="stat-label">${label}</div>`
            + `<div class="font-medium"><span class="${ok ? 'positive' : 'text-gray-500'}">${ok ? '충족' : '미달'}</span> · ${now}</div></div>`;
        document.getElementById('ins-perf-targets').innerHTML = [
            item(t.tradesMet, `거래 ${t.trades}건 이상`, `${s.trades}건`),
            item(t.daysMet, `거래일 ${t.tradingDays}일 이상`, `${p.tradingDays}일`),
            item(t.expectancyMet, `거래당 +${t.expectancyPercent}% 이상`, s.trades ? signed(Number(s.expectancyPercent).toFixed(2)) + '%' : '-'),
            item(t.profitFactorMet, `PF ${t.profitFactor} 이상`, pf),
            item(t.halvesMet, '앞·뒤 절반 모두 플러스', `${signedKrw(t.firstHalfPnl)} / ${signedKrw(t.secondHalfPnl)}`),
        ].join('');
        drawCurve(p);
    }

    function drawCurve(p) {
        const el = document.getElementById('ins-curve');
        if (!el || typeof LightweightCharts === 'undefined') return;
        if (!curveChart) {
            curveChart = LightweightCharts.createChart(el, {
                width: el.clientWidth, height: 260,
                layout: { backgroundColor: 'transparent', textColor: '#9aa8bc' },
                grid: { vertLines: { color: 'rgba(148,163,184,0.08)' }, horzLines: { color: 'rgba(148,163,184,0.08)' } },
                rightPriceScale: { borderVisible: false },
                timeScale: { borderVisible: false, timeVisible: false }
            });
            curveChart.actual = curveChart.addLineSeries({ color: '#60a5fa', lineWidth: 2, title: '실제' });
            curveChart.replay = curveChart.addLineSeries({ color: '#fbbf24', lineWidth: 1, lineStyle: 2, title: '리플레이' });
        }
        const start = toSec(p.from + 'T00:00:00+09:00');
        const pts = dedupe([{ time: start, value: 0 },
            ...p.stats.curve.map(c => ({ time: toSec(c.time), value: Number(c.cumulativePnl) }))]);
        curveChart.actual.setData(pts);
        // 규칙 변경일 표시 — 마커는 곡선 위 점에 붙는다. 변경일 이후 첫 점(없으면 그날 0점)에 단다
        const markers = (p.ruleVersions || [])
            .filter(r => r.effectiveFrom >= p.from && r.effectiveFrom <= p.to)
            .map(r => {
                const t = toSec(r.effectiveFrom + 'T00:00:00+09:00');
                const at = pts.find(x => x.time >= t) || pts[pts.length - 1];
                return { time: at.time, position: 'aboveBar', color: '#f472b6', shape: 'arrowDown', text: '규칙: ' + r.label };
            });
        curveChart.actual.setMarkers(dedupeMarkers(markers));
        curveChart.replay.setData(replayCurve || []);
        curveChart.timeScale().fitContent();
    }

    async function runReplay() {
        if (!lastPerf) return;
        const msg = document.getElementById('ins-replay-msg');
        const btn = document.getElementById('ins-replay-btn');
        const from = lastPerf.from, to = lastPerf.to;
        const days = (new Date(to) - new Date(from)) / 86400000;
        if (days > 180) {
            msg.textContent = '리플레이는 180일 이내만 됩니다. "현행 규칙" 구간에서 눌러 주세요.';
            return;
        }
        btn.disabled = true;
        msg.textContent = '리플레이 중… (분봉 날짜 수에 따라 수십 초)';
        try {
            const r = await fetch(`/api/stock/replay?from=${from}&to=${to}`);
            const data = await r.json();
            if (!r.ok) { msg.textContent = data.error || ('실패 ' + r.status); return; }
            if (!data.days.length) { msg.textContent = '이 기간에 수집된 분봉이 없습니다. 아래 카드에서 백필하세요.'; return; }
            const start = toSec(from + 'T00:00:00+09:00');
            replayCurve = dedupe([{ time: start, value: 0 },
                ...data.stats.curve.map(c => ({ time: toSec(c.time), value: Number(c.cumulativePnl) }))]);
            drawCurve(lastPerf);
            const rep = data.report;
            const actualN = lastPerf.stats.trades;
            msg.textContent = `리플레이(노랑 점선) ${data.days.length}일 · ${rep.trades}건 · 순손익 ${signedKrw(rep.totalPnl)} · `
                + `거래당 ${signed(Number(rep.expectancyPercent).toFixed(2))}% — 실제 ${actualN}건. `
                + '체결강도·호가 조건은 분봉으로 재현할 수 없어 통과로 가정합니다.';
        } catch (e) {
            msg.textContent = '리플레이 실패: ' + e.message;
        } finally {
            btn.disabled = false;
        }
    }

    // ==================== 마지막 거래일 ====================

    async function loadLastDay() {
        const sec = document.getElementById('ins-lastday');
        if (!sec) return;
        const r = await fetch('/api/stock/performance/last-day').catch(() => null);
        if (!r || r.status !== 200) { sec.style.display = 'none'; return; }
        const d = await r.json();
        sec.style.display = '';
        const today = isoDate(new Date());
        setText('ins-lastday-date', d.date === today ? '(오늘)' : `(${md(d.date)})`);
        setText('ins-lastday-sum', `${d.trades}건 · ${d.wins}승 ${d.losses}패 · ${signedKrw(d.pnl)}`);
        document.getElementById('ins-lastday-body').innerHTML = d.rows.map(t => `
            <tr data-date="${esc(t.tradingDate)}" data-code="${esc(t.stockCode)}" data-name="${esc(t.stockName || '')}"
                data-entry="${t.entryPrice ?? ''}" data-exit="${t.exitPrice ?? ''}"
                data-in="${esc(hm(t.enteredAt))}" data-out="${esc(hm(t.closedAt))}">
                <td>${esc(t.stockName || '-')} <span class="font-mono text-xs text-gray-500">${esc(t.stockCode)}</span></td>
                <td class="num">${num(t.entryPrice)}</td>
                <td class="num">${num(t.exitPrice)}</td>
                <td class="num ${cls(t.realizedPnl)}">${signedKrw(t.realizedPnl)} <span class="text-xs">${t.realizedPnlPercent != null ? signed(Number(t.realizedPnlPercent).toFixed(2)) + '%' : ''}</span></td>
                <td class="num positive">${t.mfePercent != null ? Number(t.mfePercent).toFixed(2) + '%' : '-'}</td>
                <td class="num negative">${t.maePercent != null ? Number(t.maePercent).toFixed(2) + '%' : '-'}</td>
                <td>${esc(t.closeReason || '-')}</td>
                <td class="num text-xs">${esc(hm(t.enteredAt))} → ${esc(hm(t.closedAt))}</td>
                <td><button type="button" class="btn btn-secondary btn-sm" data-chart="1">차트</button></td>
            </tr>`).join('');
    }

    // ==================== 거래별 1분봉 차트 ====================

    function onTradeClick(ev) {
        const btn = ev.target.closest('[data-chart]');
        if (!btn) return;
        const tr = btn.closest('tr');
        openTradeChart(tr.dataset);
    }

    async function openTradeChart(t) {
        const back = document.createElement('div');
        back.className = 'tr-modal-backdrop';
        back.innerHTML = `<div class="tr-modal" role="dialog" aria-modal="true">
            <div class="flex items-center justify-between mb-2">
                <div class="font-semibold">${esc(t.name || t.code)} <span class="font-mono text-xs text-gray-500">${esc(t.code)}</span> · ${esc(md(t.date))}</div>
                <button type="button" class="btn btn-secondary btn-sm" data-close="1">닫기</button>
            </div>
            <div class="tr-chart-frame" style="height:380px" id="ins-trade-chart"></div>
            <div class="text-xs text-gray-500 mt-1" id="ins-trade-msg">진입 ${esc(t.in)} @ ${num(t.entry)} → 청산 ${esc(t.out)} @ ${num(t.exit)} (평균)</div>
        </div>`;
        document.body.appendChild(back);
        const close = () => back.remove();
        back.addEventListener('click', e => { if (e.target === back || e.target.closest('[data-close]')) close(); });
        document.addEventListener('keydown', function esc(e) { if (e.key === 'Escape') { close(); document.removeEventListener('keydown', esc); } });

        const bars = await getJson(`/api/stock/bars/day?date=${encodeURIComponent(t.date)}&code=${encodeURIComponent(t.code)}`);
        const el = document.getElementById('ins-trade-chart');
        if (!bars || !bars.length) {
            el.innerHTML = '<div class="text-sm text-gray-500 p-4">이날 이 종목의 분봉이 아직 수집되지 않았습니다 (백필 필요).</div>';
            return;
        }
        if (typeof LightweightCharts === 'undefined') return;
        const chart = LightweightCharts.createChart(el, {
            width: el.clientWidth, height: 380,
            layout: { backgroundColor: 'transparent', textColor: '#9aa8bc' },
            grid: { vertLines: { color: 'rgba(148,163,184,0.08)' }, horzLines: { color: 'rgba(148,163,184,0.08)' } },
            timeScale: { timeVisible: true, secondsVisible: false, borderVisible: false }
        });
        const series = chart.addCandlestickSeries({
            upColor: '#f87171', downColor: '#60a5fa', borderVisible: false, wickUpColor: '#f87171', wickDownColor: '#60a5fa'
        });
        const sec = hhmm => toSec(`${t.date}T${hhmm}:00+09:00`);
        series.setData(bars.map(b => ({ time: sec(b.time.substring(0, 5)), open: b.open, high: b.high, low: b.low, close: b.close })));
        const m = [];
        if (t.in && t.in !== '-') m.push({ time: sec(t.in), position: 'belowBar', color: '#34d399', shape: 'arrowUp', text: '매수 ' + num(t.entry) });
        if (t.out && t.out !== '-') m.push({ time: sec(t.out), position: 'aboveBar', color: '#fbbf24', shape: 'arrowDown', text: '매도 ' + num(t.exit) });
        series.setMarkers(m.sort((a, b) => a.time - b.time));
        if (t.entry) series.createPriceLine({ price: Number(t.entry), color: '#34d399', lineWidth: 1, lineStyle: 2, title: '진입' });
        chart.timeScale().fitContent();
    }

    // ==================== 분봉 수집 ====================

    async function loadBars() {
        const [st, cov] = await Promise.all([
            getJson('/api/stock/bars/status'),
            getJson('/api/stock/bars/coverage?from=' + isoDate(addDays(new Date(), -400)) + '&to=' + isoDate(new Date()))
        ]);
        if (st) {
            setText('ins-bars-job', st.running
                ? `수집 중 (${st.mode}) ${st.daysDone}/${st.daysTotal}일 · ${st.currentDate ? md(st.currentDate) : ''}`
                : (st.message ? '마지막 작업: ' + st.message : '대기'));
        }
        if (cov) {
            const days = Object.keys(cov).sort();
            let complete = 0, failed = 0, partial = 0;
            days.forEach(d => {
                const c = cov[d];
                complete += (c.COMPLETE || 0) + (c.NO_DATA || 0);
                failed += c.FAILED || 0;
                partial += c.PARTIAL || 0;
            });
            const el = document.getElementById('ins-bars-coverage');
            el.innerHTML = days.length === 0
                ? '<span class="text-gray-500">수집된 분봉이 없습니다. 아래에서 기간을 정해 백필하면 리플레이를 쓸 수 있습니다.</span>'
                : `<b>${days.length}</b>거래일 (${md(days[0])} ~ ${md(days[days.length - 1])}) · 종목·일 ${complete.toLocaleString()}건 완료`
                  + (partial ? ` · <span class="negative">부분 ${partial}</span>` : '')
                  + (failed ? ` · <span class="negative">실패 ${failed}</span> (다시 백필하면 실패분만 받습니다)` : '');
        }
    }

    function initBackfillDates() {
        const to = document.getElementById('ins-bf-to');
        const from = document.getElementById('ins-bf-from');
        if (to && !to.value) to.value = isoDate(addDays(new Date(), -1));
        if (from && !from.value) from.value = isoDate(addDays(new Date(), -30));
    }

    async function startBackfill() {
        const from = document.getElementById('ins-bf-from').value;
        const to = document.getElementById('ins-bf-to').value;
        const msg = document.getElementById('ins-bf-msg');
        if (!from || !to) { msg.textContent = '기간을 정하세요'; return; }
        const r = await fetch(`/api/stock/bars/backfill?from=${from}&to=${to}`, { method: 'POST' }).catch(() => null);
        if (!r) { msg.textContent = '요청 실패'; return; }
        const data = await r.json().catch(() => ({}));
        msg.textContent = r.status === 202 ? '백필을 시작했습니다. 진행은 위에 표시됩니다.' : (data.error || ('실패 ' + r.status));
        loadBars();
    }

    // ==================== 유틸 ====================

    async function getJson(url) {
        try {
            const r = await fetch(url, { headers: { Accept: 'application/json' } });
            if (!r.ok || r.status === 204) return null;
            return await r.json();
        } catch (e) { return null; }
    }
    function toSec(iso) { return Math.floor(new Date(iso).getTime() / 1000) + KST_SHIFT; }
    function dedupe(pts) {
        const m = new Map();
        pts.filter(p => p.value != null && !isNaN(p.value)).forEach(p => m.set(p.time, p));
        return [...m.values()].sort((a, b) => a.time - b.time);
    }
    function dedupeMarkers(ms) {
        const m = new Map();
        ms.forEach(x => m.set(x.time, m.has(x.time) ? { ...x, text: m.get(x.time).text + ' / ' + x.text } : x));
        return [...m.values()].sort((a, b) => a.time - b.time);
    }
    /** 한국 날짜 yyyy-mm-dd */
    function isoDate(d) { return new Date(d.getTime() + 9 * 3600000).toISOString().substring(0, 10); }
    function addDays(d, n) { return new Date(d.getTime() + n * 86400000); }
    function md(s) {
        if (!s) return '-';
        const [y, m, d] = String(s).substring(0, 10).split('-').map(Number);
        return `${m}/${d}(${'일월화수목금토'[new Date(Date.UTC(y, m - 1, d)).getUTCDay()]})`;
    }
    /** "2026-12-26T09:33:12+09:00" → "09:33" */
    function hm(s) { return s ? String(s).substring(11, 16) : '-'; }
    function num(v) { return v == null || v === '' ? '-' : Math.round(Number(v)).toLocaleString('ko-KR'); }
    function krw(v) { return v == null ? '-' : num(v) + '원'; }
    function signed(v) { const s = String(v); return s.startsWith('-') ? s : '+' + s; }
    function signedKrw(v) { return v == null ? '-' : signed(num(v)) + '원'; }
    function cls(v) { const n = Number(v || 0); return n > 0 ? 'pnl-positive' : n < 0 ? 'pnl-negative' : ''; }
    function esc(s) {
        return String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    }
    function setText(id, t) { const el = document.getElementById(id); if (el) el.textContent = t; }
})();
