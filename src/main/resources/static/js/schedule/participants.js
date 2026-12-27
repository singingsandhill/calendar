import { schedule, participants, selection } from './state.js';
import { updateCalendarDisplay } from './calendar.js';
import { refreshVoteButtons } from './voting.js';
import { confirmDiscard, reloadPage } from './unsaved.js';

// 이 기기에서 마지막으로 고른 이름 — 다음에 열 때 다시 고르지 않게 한다
const REMEMBERED_KEY = `datedate.participant.${schedule.scheduleId}`;

function rememberParticipant(id) {
    try {
        if (id) localStorage.setItem(REMEMBERED_KEY, String(id));
        else localStorage.removeItem(REMEMBERED_KEY);
    } catch { /* private mode: 기억하지 못할 뿐 동작은 같다 */ }
}

export function restoreParticipant() {
    let id = null;
    try { id = Number(localStorage.getItem(REMEMBERED_KEY)); } catch { /* noop */ }
    if (!participants.some(p => p.id === id)) return;
    document.getElementById('participantSelect').value = String(id);
    applyParticipant(id);
}

export function onParticipantChange() {
    const select = document.getElementById('participantSelect');
    if (!confirmDiscard()) {
        select.value = String(selection.currentParticipantId);
        return;
    }
    const id = select.value ? parseInt(select.value) : null;
    rememberParticipant(id);
    applyParticipant(id);
}

function applyParticipant(id) {
    selection.currentParticipantId = id;

    selection.selectedDays.clear();
    const calendarBody = document.getElementById('calendarBody');
    if (selection.currentParticipantId) {
        const participant = participants.find(p => p.id === selection.currentParticipantId);
        if (participant && participant.selections) {
            participant.selections.forEach(day => selection.selectedDays.add(day));
        }
        if (participant && calendarBody) {
            calendarBody.style.setProperty('--current-color', participant.color);
        }
    } else if (calendarBody) {
        calendarBody.style.removeProperty('--current-color');
    }

    updateCalendarDisplay();
    refreshVoteButtons();
}

export function openAddParticipantModal() {
    if (!confirmDiscard()) return;
    document.getElementById('addParticipantModal').classList.add('show');
    document.getElementById('participantName').focus();
}

export function closeAddParticipantModal() {
    document.getElementById('addParticipantModal').classList.remove('show');
    document.querySelector('[data-action="participant.openModal"]').focus();
}

async function handleAddParticipant(e) {
    e.preventDefault();
    const name = document.getElementById('participantName').value.trim();

    try {
        const added = await window.api.addParticipant(schedule.scheduleId, name);
        window.dataLayer = window.dataLayer || [];
        window.dataLayer.push({
            event: 'participant_added',
            schedule_id: schedule.scheduleId,
            participant_count_after: participants.length + 1
        });
        rememberParticipant(added.id);
        reloadPage();
    } catch (error) {
        window.toast.error(error.message);
    }
}

export function bindParticipantForm() {
    const form = document.getElementById('addParticipantForm');
    if (form) {
        form.addEventListener('submit', handleAddParticipant);
    }

    const select = document.getElementById('participantSelect');
    if (select) {
        select.addEventListener('change', onParticipantChange);
    }
}
