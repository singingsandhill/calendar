// 편집 모드 — 평소에는 "편집" 글자만 보이고, 누르면 투표 버튼 자리에 삭제가 나온다 (ADR datedate/domain/0017)
import { participants, locations, menus, timeSlots, messages } from './state.js';
import { renderTimeSlots, slotLabel } from './timeslots.js';
import { confirmDiscard, reloadPage } from './unsaved.js';

const EDITABLE = '.location-section, .participant-section';

// 이름은 사용자 입력이라 치환 문자열($& 등)로 해석되지 않게 함수로 넣는다
function fill(template, ...args) {
    return args.reduce((text, arg, i) => text.replace(`{${i}}`, () => String(arg)), template);
}

function setEditing(section, editing) {
    section.classList.toggle('is-editing', editing);
    section.querySelector('.edit-toggle').textContent = editing ? messages.editDone : messages.editStart;
}

export function toggleEdit(button) {
    const section = button.closest(EDITABLE);
    setEditing(section, !section.classList.contains('is-editing'));
}

// ==================== 투표 항목 ====================

// 표가 없는 항목은 다시 추가하면 되므로 바로 지우고, 표가 있으면 확인을 받는다
async function deleteItem(button, { items, id, label, remove, render }) {
    const item = items.find(i => i.id === id);
    if (!item) return;
    if (item.voteCount > 0 && !confirm(fill(messages.confirmItemTemplate, label(item), item.voteCount))) return;

    const section = button.closest(EDITABLE);
    button.disabled = true;
    try {
        await remove(id);
    } catch (error) {
        button.disabled = false;
        window.toast.error(error.message);
        return;
    }
    items.splice(items.indexOf(item), 1);
    render(button);
    if (items.length === 0) {
        setEditing(section, false);
    } else {
        section.querySelector('.edit-toggle').focus();
    }
}

function removeRow(button, emptyMessage) {
    const list = button.closest('.location-list');
    button.closest('.location-item').remove();
    if (list.querySelector('.location-item')) return;
    const empty = document.createElement('p');
    empty.className = 'empty-locations';
    empty.textContent = emptyMessage;
    list.appendChild(empty);
}

export function deleteLocation(button) {
    return deleteItem(button, {
        items: locations,
        id: Number(button.dataset.locationId),
        label: location => location.name,
        remove: id => window.api.deleteLocation(id),
        render: target => removeRow(target, messages.locationEmpty)
    });
}

export function deleteMenu(button) {
    return deleteItem(button, {
        items: menus,
        id: Number(button.dataset.menuId),
        label: menu => menu.name,
        remove: id => window.api.deleteMenu(id),
        render: target => removeRow(target, messages.menuEmpty)
    });
}

export function deleteTimeSlot(button) {
    return deleteItem(button, {
        items: timeSlots,
        id: Number(button.dataset.timeSlotId),
        label: slotLabel,
        remove: id => window.api.deleteTimeSlot(id),
        render: renderTimeSlots
    });
}

// ==================== 참여자 ====================
// 이름은 달력·투표·응답 현황에 모두 나오므로 성공하면 추가와 같이 새로 고친다

let renamingId = null;

export function openRenameModal(button) {
    if (!confirmDiscard()) return;
    renamingId = Number(button.dataset.participantId);
    const input = document.getElementById('renameParticipantName');
    input.value = participants.find(p => p.id === renamingId).name;
    document.getElementById('renameParticipantModal').classList.add('show');
    input.focus();
}

export function closeRenameModal() {
    document.getElementById('renameParticipantModal').classList.remove('show');
    document.querySelector(`.legend-rename-btn[data-participant-id="${renamingId}"]`)?.focus();
}

export function bindRenameForm() {
    document.getElementById('renameParticipantForm').addEventListener('submit', async (event) => {
        event.preventDefault();
        const name = document.getElementById('renameParticipantName').value.trim();
        try {
            await window.api.renameParticipant(renamingId, name);
            reloadPage();
        } catch (error) {
            window.toast.error(error.message);
        }
    });
}

export async function deleteParticipant(button) {
    const participant = participants.find(p => p.id === Number(button.dataset.participantId));
    if (!participant || !confirmDiscard()) return;
    if (!confirm(fill(messages.confirmParticipantTemplate, participant.name))) return;
    try {
        await window.api.deleteParticipant(participant.id);
        reloadPage();
    } catch (error) {
        window.toast.error(error.message);
    }
}
