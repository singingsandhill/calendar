// 참여자 → 만드는 사람 전환: 저장 직후 한 번만 "나도 일정 만들기" (docs/seo/2026-12-19-kakao-share-feasibility.md §E)
// 이 기기에서 만든 일정(DDAnalytics.isOwnedSchedule)이면 보이지 않는다. 일정마다 한 번만.
import { schedule } from './state.js';

const SHOWN_KEY_PREFIX = 'datedate.createCta.shown.';
const CREATE_ENTRY_POINT = 'post_vote_cta';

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

// 이 화면의 생성 모달은 주최자 ID(SCHEDULE_DATA.ownerId)로 만든다 — 참여자는 홈 시작 폼에서 자기 ID 로 시작해야 한다.
// 그 뒤 schedule_created 에 entry_point 를 붙여 카드 클릭 → 생성을 이어 본다.
export function openCreateFromCta() {
    track('create_cta_clicked');
    document.getElementById('createOwnCta').hidden = true;
    window.DDAnalytics?.setCreateEntryPoint(CREATE_ENTRY_POINT);
    const target = '/#start-form';
    window.location.href = window.localeUrl ? window.localeUrl(target) : target;
}

export function dismissCreateCta() {
    document.getElementById('createOwnCta').hidden = true;
}
