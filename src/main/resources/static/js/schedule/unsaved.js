// 저장하지 않은 날짜 보호 — 이름 전환·새로고침·이름 추가/수정/삭제 전에 확인한다
import { participants, selection, messages } from './state.js';

let leaving = false;

export function hasUnsavedDays() {
    const participant = participants.find(p => p.id === selection.currentParticipantId);
    if (!participant) return false;
    const saved = new Set(participant.selections || []);
    return saved.size !== selection.selectedDays.size
        || [...selection.selectedDays].some(day => !saved.has(day));
}

/** 버려도 되면 true. 저장하지 않은 날짜가 없으면 묻지 않는다. */
export function confirmDiscard() {
    return !hasUnsavedDays() || confirm(messages.unsavedConfirm);
}

/** 이미 확인을 받은 새로고침 — 브라우저의 "나가시겠습니까" 창이 한 번 더 뜨지 않게 한다. */
export function reloadPage() {
    leaving = true;
    window.location.reload();
}

export function bindUnloadGuard() {
    window.addEventListener('beforeunload', (event) => {
        if (leaving || !hasUnsavedDays()) return;
        event.preventDefault();
        event.returnValue = '';
    });
}
