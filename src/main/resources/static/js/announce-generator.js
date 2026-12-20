/**
 * 97 Runners 공지 이미지 생성기
 *
 * 크루 템플릿 배경(1080×1350) 위에 입력한 글씨를 캔버스로 그려 PNG 로 내려받는다.
 * - 배경 URL: 템플릿 라디오의 data-bg (콘텐츠 해시 경로라 하드코딩하지 않는다)
 * - 글꼴: 기존 게시물과 픽셀 겹침률(IoU)로 골랐다 — 한글·상세 안내 Pretendard(announce.html 이 렌더 차단
 *   stylesheet 로 불러 @font-face 가 먼저 등록된다), 포스터 숫자 Anton, 월 약어 Alumni Sans(runners.css @font-face)
 * - 좌표·크기: 크루가 실제로 올린 게시물(1080×1350)에서 잰 글자 잉크 상자 기준
 */
(function () {
    'use strict';

    const W = 1080;
    const H = 1350;
    const FONT = '"Pretendard Variable", Pretendard, sans-serif';
    const DIGIT_FONT = 'Anton, ' + FONT;
    const MONTH_FONT = '"Alumni Sans", ' + FONT;

    const NAVY = '#0A0A22';
    const RED = '#DE3A14';
    const GRID_RED = '#D9472B';
    const YELLOW = '#EFFF00';
    const CALENDAR_BG = '#090A21';

    const DAYS_KO = ['일', '월', '화', '수', '목', '금', '토'];
    const MONTHS_EN = ['JAN', 'FEB', 'MAR', 'APR', 'MAY', 'JUN', 'JUL', 'AUG', 'SEP', 'OCT', 'NOV', 'DEC'];

    // 월간 일정표 템플릿의 칸 선(선 중심) — 7열 × 5줄
    const GRID = { left: 66.5, colW: 136.2, top: 377.5, rowStep: 175.75, rowH: 170, strip: 34 };

    let canvas, ctx, form, downloadBtn, eventsBox, eventRowTpl;
    const bgCache = {};
    let renderSeq = 0;

    document.addEventListener('DOMContentLoaded', init);

    function init() {
        canvas = document.getElementById('announceCanvas');
        if (!canvas) return;
        ctx = canvas.getContext('2d');
        form = document.getElementById('announceForm');
        downloadBtn = document.getElementById('downloadBtn');
        eventsBox = document.getElementById('announceEvents');
        eventRowTpl = document.getElementById('announceEventRow');

        fillMonthOptions(document.getElementById('announceMonth'));
        addEventRow();

        document.querySelectorAll('input[name="announceTemplate"]').forEach(function (radio) {
            radio.addEventListener('change', function () {
                showFieldsFor(currentTemplate().dataset.layout);
                render();
            });
        });
        form.addEventListener('input', debounce(render, 150));
        document.getElementById('addEventBtn').addEventListener('click', function () {
            addEventRow().querySelector('input').focus();
        });
        eventsBox.addEventListener('click', function (e) {
            const btn = e.target.closest('.runners-announce-event-remove');
            if (!btn) return;
            btn.closest('.runners-announce-event').remove();
            render();
        });
        downloadBtn.addEventListener('click', downloadImage);

        showFieldsFor(currentTemplate().dataset.layout);
        render();
    }

    function currentTemplate() {
        return document.querySelector('input[name="announceTemplate"]:checked');
    }

    function showFieldsFor(layout) {
        form.querySelectorAll('[data-layouts]').forEach(function (el) {
            el.hidden = !el.dataset.layouts.split(' ').includes(layout);
        });
    }

    // 지난달 ~ 11개월 뒤, 기본값은 다음 달 (일정표는 보통 미리 올린다)
    function fillMonthOptions(select) {
        const now = new Date();
        for (let i = -1; i <= 11; i++) {
            const d = new Date(now.getFullYear(), now.getMonth() + i, 1);
            const value = d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0');
            const option = new Option(d.getFullYear() + '년 ' + (d.getMonth() + 1) + '월', value);
            option.selected = i === 1;
            select.add(option);
        }
    }

    function addEventRow() {
        const row = eventRowTpl.content.firstElementChild.cloneNode(true);
        eventsBox.appendChild(row);
        return row;
    }

    function readValues() {
        const val = function (id) { return document.getElementById(id).value.trim(); };
        return {
            title: val('announceTitle'),
            date: val('announceDate'),
            time: val('announceTime'),
            note: val('announceNote'),
            place: val('announceLocation'),
            pace: val('announcePace'),
            join: val('announceJoin'),
            month: val('announceMonth'),
            events: Array.from(eventsBox.querySelectorAll('.runners-announce-event')).map(function (row) {
                return {
                    day: parseInt(row.querySelector('[data-field="day"]').value, 10),
                    text: row.querySelector('[data-field="text"]').value.trim()
                };
            })
        };
    }

    // ==================== 렌더링 ====================

    async function render() {
        const seq = ++renderSeq;
        const radio = currentTemplate();
        const layout = radio.dataset.layout;
        const v = readValues();

        const [bg] = await Promise.all([loadImage(radio.dataset.bg), loadFonts(v)]);
        if (seq !== renderSeq) return; // 더 최신 입력으로 다시 그리는 중

        ctx.drawImage(bg, 0, 0, W, H);
        if (layout === 'poster') drawPoster(v);
        else if (layout === 'detail') drawDetail(v);
        else if (layout === 'calendar') drawCalendar(v);
        downloadBtn.disabled = false;
    }

    function loadImage(src) {
        if (!bgCache[src]) {
            bgCache[src] = new Promise(function (resolve, reject) {
                const img = new Image();
                img.onload = function () { resolve(img); };
                img.onerror = reject;
                img.src = src;
            });
        }
        return bgCache[src];
    }

    // Pretendard 는 유니코드 범위별 조각 글꼴이라 그릴 글자를 넘겨 필요한 조각만 받는다
    function loadFonts(v) {
        if (!document.fonts || !document.fonts.load) return Promise.resolve();
        const text = [v.title, v.place, v.note, v.pace, v.join, '0123456789.:~/()월일AMPM']
            .concat(DAYS_KO, MONTHS_EN, v.events.map(function (e) { return e.text; }))
            .join('');
        const specs = ['200', '500', '800', '900'].map(function (weight) { return weight + ' 40px ' + FONT; })
            .concat(['400 40px ' + DIGIT_FONT, '900 40px ' + MONTH_FONT]);
        return Promise.all(specs.map(function (spec) {
            return document.fonts.load(spec, text);
        })).catch(function () { /* 글꼴 실패 시 대체 글꼴로 그린다 */ });
    }

    /**
     * 글자 잉크 상자의 중심을 (cx, cy) 에 맞춰 가운데 정렬로 그린다.
     * scaleX 로 가로 비율을 맞추고(포스터 숫자 Anton 1.1배 — 기존 게시물 실측), maxWidth 를 넘으면 글자 크기를 줄인다.
     */
    function drawText(text, cx, cy, opts) {
        if (!text) return;
        const scaleX = opts.scaleX || 1;
        const maxWidth = opts.maxWidth || 960;
        const family = opts.family || FONT;
        let size = opts.size;
        ctx.font = opts.weight + ' ' + size + 'px ' + family;
        const width = ctx.measureText(text).width * scaleX;
        if (width > maxWidth) {
            size = size * maxWidth / width;
            ctx.font = opts.weight + ' ' + size + 'px ' + family;
        }
        const m = ctx.measureText(text);
        ctx.save();
        ctx.fillStyle = opts.color;
        ctx.textAlign = 'center';
        ctx.textBaseline = 'alphabetic';
        ctx.translate(cx, cy + (m.actualBoundingBoxAscent - m.actualBoundingBoxDescent) / 2);
        ctx.scale(scaleX, 1);
        ctx.fillText(text, 0, 0);
        ctx.restore();
    }

    // 정기런 포스터 — 로고 아래 제목 / 큰 날짜·시간 / 장소
    function drawPoster(v) {
        const korean = { size: 102, weight: 800, color: NAVY, maxWidth: 900 };
        const digits = { size: 184, weight: 400, family: DIGIT_FONT, color: NAVY, scaleX: 1.1, maxWidth: 900 };
        drawText(v.title, 540, 477, korean);
        drawText(formatShortDate(v.date), 540, 649.5, digits);
        drawText(v.time, 540, 826.5, digits);
        drawText(v.place, 540, 1022, korean);
    }

    // 상세 안내 — DATE / PLACE / PACE / JOIN 라벨 아래 값
    function drawDetail(v) {
        const value = { size: 45, weight: 500, color: RED, maxWidth: 900 };
        drawText(formatDetailDateTime(v.date, v.time), 540, 363.5, value);
        drawText(v.note, 540, 410.5, { size: 29, weight: 500, color: RED, maxWidth: 900 });
        drawText(v.place, 540, 608.5, value);
        drawText(v.pace, 540, 844, value);
        drawText(v.join, 540, 1075.5, value);
    }

    // 월간 일정표 — 왼쪽 위 월 약어, 칸마다 날짜 띠, 일정 있는 날은 노란 동그라미 + 기울인 노란 문구,
    // 그 달에 없는 칸은 기존 게시물처럼 지운다
    function drawCalendar(v) {
        if (!v.month) return;
        const parts = v.month.split('-').map(Number);
        const year = parts[0];
        const month = parts[1];
        const lead = new Date(year, month - 1, 1).getDay();
        const days = new Date(year, month, 0).getDate();

        const events = {};
        v.events.forEach(function (e) {
            if (!e.text || !(e.day >= 1 && e.day <= days)) return;
            (events[e.day] = events[e.day] || []).push(e.text);
        });

        drawMonthLabel(MONTHS_EN[month - 1]);

        // 6주에 걸치는 달은 넘친 날(36번째 칸~)을 같은 요일의 첫 줄 빈칸에 넣는다 (종이 달력 방식)
        const cellOf = function (day) { return (lead + day - 1) % 35; };
        const used = new Array(35).fill(false);
        for (let day = 1; day <= days; day++) used[cellOf(day)] = true;
        eraseUnusedCells(used);

        for (let day = 1; day <= days; day++) {
            const idx = cellOf(day);
            const x0 = GRID.left + (idx % 7) * GRID.colW;
            const y0 = GRID.top + Math.floor(idx / 7) * GRID.rowStep;
            const cx = x0 + GRID.colW / 2;
            const numY = y0 + GRID.strip / 2;

            ctx.strokeStyle = GRID_RED;
            ctx.lineWidth = 2;
            ctx.beginPath();
            ctx.moveTo(x0, y0 + GRID.strip);
            ctx.lineTo(x0 + GRID.colW, y0 + GRID.strip);
            ctx.stroke();

            if (events[day]) {
                ctx.fillStyle = YELLOW;
                ctx.beginPath();
                ctx.arc(cx, numY, 14, 0, Math.PI * 2);
                ctx.fill();
                drawCellText(events[day].join(' '), cx, y0 + GRID.strip + (GRID.rowH - GRID.strip) / 2);
            }
            drawText(String(day), cx, numY, { size: 22, weight: 200, color: RED });
        }
    }

    // 안 쓰는 칸을 배경색으로 덮는다. 쓰는 칸과 함께 쓰는 세로선은 남긴다 (선 두께 2~3px)
    function eraseUnusedCells(used) {
        ctx.fillStyle = CALENDAR_BG;
        for (let i = 0; i < 35; i++) {
            if (used[i]) continue;
            const col = i % 7;
            const lineL = Math.round(GRID.left + col * GRID.colW);
            const lineR = Math.round(GRID.left + (col + 1) * GRID.colW);
            const x0 = col > 0 && used[i - 1] ? lineL + 2 : lineL - 3;
            const x1 = col < 6 && used[i + 1] ? lineR - 1 : lineR + 3;
            const y0 = Math.round(GRID.top + Math.floor(i / 7) * GRID.rowStep) - 3;
            ctx.fillRect(x0, y0, x1 - x0, GRID.rowH + 6);
        }
    }

    // 월 약어 — 잉크 왼쪽 위가 (68, 77), 높이 208 (기존 게시물 "DEC"). 오른쪽 제목과 겹치지 않게 폭 600 이하
    function drawMonthLabel(label) {
        ctx.font = '900 338px ' + MONTH_FONT;
        const m = ctx.measureText(label);
        const inkWidth = m.actualBoundingBoxLeft + m.actualBoundingBoxRight;
        const scaleX = Math.min(1, 600 / inkWidth);
        ctx.save();
        ctx.fillStyle = RED;
        ctx.textAlign = 'left';
        ctx.textBaseline = 'alphabetic';
        ctx.translate(68 + m.actualBoundingBoxLeft * scaleX, 77 + m.actualBoundingBoxAscent);
        ctx.scale(scaleX, 1);
        ctx.fillText(label, 0, 0);
        ctx.restore();
    }

    // 칸 안 일정 문구 — 칸 폭을 넘으면 줄바꿈하고, -15° 기울인 외곽 상자가 칸(134px) 밖으로 나가면 글자를 줄인다
    function drawCellText(text, cx, cy) {
        const angle = -15 * Math.PI / 180;
        const cos = Math.cos(angle);
        const sin = Math.abs(Math.sin(angle));
        let size = 28;
        let lines;
        for (;;) {
            ctx.font = '900 ' + size + 'px ' + FONT;
            lines = wrapLines(text, 124);
            const lineW = Math.max.apply(null, lines.map(function (l) { return ctx.measureText(l).width; }));
            const blockH = lines.length * size * 1.15;
            if ((lineW * cos + blockH * sin <= 134 && lineW * sin + blockH * cos <= 134) || size <= 14) break;
            size -= 1;
        }
        const lineHeight = size * 1.15;
        ctx.save();
        ctx.fillStyle = YELLOW;
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.translate(cx, cy);
        ctx.rotate(angle);
        lines.forEach(function (line, i) {
            ctx.fillText(line, 0, (i - (lines.length - 1) / 2) * lineHeight);
        });
        ctx.restore();
    }

    // 공백 단위로 줄을 나누고, 한 단어가 폭을 넘으면 글자 단위로 자른다
    function wrapLines(text, maxWidth) {
        const lines = [];
        let line = '';
        text.split(/\s+/).filter(Boolean).forEach(function (word) {
            const candidate = line ? line + ' ' + word : word;
            if (ctx.measureText(candidate).width <= maxWidth) {
                line = candidate;
                return;
            }
            if (line) lines.push(line);
            line = '';
            for (const ch of word) {
                if (line && ctx.measureText(line + ch).width > maxWidth) {
                    lines.push(line);
                    line = ch;
                } else {
                    line += ch;
                }
            }
        });
        if (line) lines.push(line);
        return lines;
    }

    // ==================== 포맷 ====================

    function parseDate(dateStr) {
        const p = dateStr.split('-').map(Number);
        return new Date(p[0], p[1] - 1, p[2]);
    }

    // 2026-12-23 → 26.12.23
    function formatShortDate(dateStr) {
        if (!dateStr) return '';
        const p = dateStr.split('-');
        return p[0].slice(2) + '.' + p[1] + '.' + p[2];
    }

    // 2026-12-23 + 19:30 → 12월 23일 (수)   7:30 PM
    function formatDetailDateTime(dateStr, timeStr) {
        const parts = [];
        if (dateStr) {
            const d = parseDate(dateStr);
            parts.push((d.getMonth() + 1) + '월 ' + d.getDate() + '일 (' + DAYS_KO[d.getDay()] + ')');
        }
        if (timeStr) {
            const t = timeStr.split(':').map(Number);
            parts.push((t[0] % 12 || 12) + ':' + String(t[1]).padStart(2, '0') + (t[0] < 12 ? ' AM' : ' PM'));
        }
        return parts.join('   ');
    }

    function downloadImage() {
        const v = readValues();
        const radio = currentTemplate();
        const stamp = radio.dataset.layout === 'calendar' ? v.month : (v.date || 'announce');
        const link = document.createElement('a');
        link.download = '97runners_' + radio.value + '_' + stamp + '.png';
        link.href = canvas.toDataURL('image/png');
        link.click();
    }

    function debounce(func, wait) {
        let timeout;
        return function () {
            clearTimeout(timeout);
            timeout = setTimeout(func, wait);
        };
    }
})();
