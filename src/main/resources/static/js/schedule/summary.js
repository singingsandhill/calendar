// 응답 현황 한 줄 + 가장 많이 되는 날 (docs/seo/2026-12-19-kakao-share-feasibility.md §C·D)
// 참여자가 스스로 추가되는 구조라 "모두 응답" 을 단정하지 않고 "추가된 N명" 범위를 밝힌다.
import { participants, messages } from './state.js';
import { dayIndexToDate } from './utils.js';
import { shareResult } from './share.js';

const MIN_PARTICIPANTS = 2;   // 혼자면 겹침이 의미 없다
const MIN_OVERLAP = 2;        // 2명 이상 겹친 날만 "가장 많이 되는 날"
const MAX_DAYS_SHOWN = 2;

const dayFormat = new Intl.DateTimeFormat(document.documentElement.lang || 'ko',
    { month: 'long', day: 'numeric', weekday: 'short' });

let current = { bestDays: [], max: 0, total: 0 };

function fill(template, ...args) {
    return args.reduce((s, arg, i) => s.replace('{' + i + '}', () => String(arg)), template);
}

export function computeSummary(list) {
    const total = list.length;
    const responded = list.filter(p => p.selections && p.selections.length > 0).length;
    const counts = new Map();
    list.forEach(p => (p.selections || []).forEach(d => counts.set(d, (counts.get(d) || 0) + 1)));
    let max = 0;
    counts.forEach(v => { if (v > max) max = v; });
    const bestDays = max >= MIN_OVERLAP
        ? [...counts].filter(([, v]) => v === max).map(([d]) => d).sort((a, b) => a - b)
        : [];
    return { total, responded, max, bestDays };
}

function daysLabel(days) {
    const shown = days.slice(0, MAX_DAYS_SHOWN).map(d => dayFormat.format(dayIndexToDate(d))).join(', ');
    return days.length > MAX_DAYS_SHOWN ? fill(messages.summaryMoreDays, shown, days.length - MAX_DAYS_SHOWN) : shown;
}

export function renderSummary() {
    const box = document.getElementById('responseSummary');
    if (!box) return;
    const s = computeSummary(participants);
    current = s;
    if (s.total < MIN_PARTICIPANTS) {
        box.hidden = true;
        return;
    }
    const status = s.responded === s.total
        ? fill(messages.summaryAllResponded, s.total)
        : fill(messages.summaryResponded, s.total, s.responded);
    document.getElementById('summaryStatus').textContent = status;

    const best = document.getElementById('summaryBest');
    const shareBtn = document.getElementById('summaryShareBtn');
    if (s.bestDays.length > 0) {
        best.textContent = fill(messages.summaryBest, daysLabel(s.bestDays), s.max);
        best.disabled = false;
        shareBtn.hidden = false;
    } else {
        best.textContent = messages.summaryNone;
        best.disabled = true;
        shareBtn.hidden = true;
    }
    box.hidden = false;
}

/** 가장 많이 되는 첫 날짜 칸으로 스크롤하고 포커스. */
export function focusBestDay() {
    const day = current.bestDays[0];
    if (!day) return;
    const cell = document.querySelector(`.calendar-day[data-day="${day}"]`);
    if (!cell) return;
    cell.scrollIntoView({ behavior: 'smooth', block: 'center' });
    cell.focus({ preventScroll: true });
}

export function shareSummaryResult() {
    if (current.bestDays.length === 0) return;
    shareResult(fill(messages.summaryResultText, daysLabel(current.bestDays), current.total, current.max));
}
