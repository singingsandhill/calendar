// 참여자 → 만드는 사람 전환: 저장 직후 한 번만 "나도 일정 만들기" (docs/seo/2026-12-19-kakao-share-feasibility.md §E)
// 이 기기에서 만든 일정(DDAnalytics.isOwnedSchedule)이면 보이지 않는다. 일정마다 한 번만.
import { schedule } from './state.js';

const SHOWN_KEY_PREFIX = 'datedate.createCta.shown.';

function track(event) {
    window.dataLayer = window.dataLayer || [];
    window.dataLayer.push({ event, schedule_id: schedule.scheduleId });
}

export function maybeShowCreateCta() {
    const box = document.getElementById('createOwnCta');
    if (!box) return;
    if (window.DDAnalytics && window.DDAnalytics.isOwnedSchedule(schedule.ownerId)) return;
    const key = SHOWN_KEY_PREFIX + schedule.scheduleId;
    try {
        if (localStorage.getItem(key)) return;
        localStorage.setItem(key, '1');
    } catch (e) { /* private mode: 그래도 이번 한 번은 보여 준다 */ }
    box.hidden = false;
    track('create_cta_shown');
}

export function openCreateFromCta() {
    track('create_cta_clicked');
    document.getElementById('createOwnCta').hidden = true;
    if (typeof window.openCreateModal === 'function') {
        window.openCreateModal();
    } else {
        window.location.href = '/#start-form';
    }
}

export function dismissCreateCta() {
    document.getElementById('createOwnCta').hidden = true;
}
