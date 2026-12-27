import { renderCalendar, resetSelections, saveSelections } from './calendar.js';
import {
    bindParticipantForm,
    restoreParticipant,
    openAddParticipantModal,
    closeAddParticipantModal
} from './participants.js';
import { bindVotingInputs, addLocation, voteLocation, addMenu, voteMenu } from './voting.js';
import { initTimeSlots, refreshDayOptions, addTimeSlot, voteTimeSlot } from './timeslots.js';
import {
    toggleEdit,
    bindRenameForm,
    openRenameModal,
    closeRenameModal,
    deleteParticipant,
    deleteLocation,
    deleteMenu,
    deleteTimeSlot
} from './edit.js';
import { bindUnloadGuard } from './unsaved.js';
import { copyLink } from './utils.js';
import { initShare, shareKakao } from './share.js';
import { renderSummary, focusBestDay, shareSummaryResult } from './summary.js';
import { maybeShowCreateCta, openCreateFromCta, dismissCreateCta } from './cta.js';
import {
    initDescription,
    openDescriptionEditor,
    closeDescriptionEditor,
    saveDescription
} from './description.js';

const ONBOARDING_DISMISSED_KEY = 'datedate.onboarding.dismissed';

function lsGet(key) {
    try { return localStorage.getItem(key); } catch { return null; }
}
function lsSet(key, value) {
    try { localStorage.setItem(key, value); } catch { /* private mode 등 */ }
}
function lsRemove(key) {
    try { localStorage.removeItem(key); } catch { /* noop */ }
}

function setBannerOpen(open) {
    const banner = document.getElementById('onboardingBanner');
    const toggle = document.getElementById('onboardingHelpToggle');
    if (!banner) return;
    banner.hidden = !open;
    if (toggle) {
        toggle.hidden = open;
        toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
    }
}

function initOnboardingBanner() {
    const banner = document.getElementById('onboardingBanner');
    if (!banner) return;
    const dismissed = lsGet(ONBOARDING_DISMISSED_KEY) === 'true';
    const defaultOpen = banner.dataset.defaultOpen === 'true';
    setBannerOpen(!dismissed && defaultOpen);
}

const actions = {
    'selections.reset': () => resetSelections(),
    // 저장된 날짜가 바뀌면 시간 투표의 날짜 드롭다운(누군가 고른 날)도 갱신
    'selections.save': () => saveSelections().then((saved) => {
        refreshDayOptions();
        renderSummary();
        if (saved) maybeShowCreateCta();
    }),
    'participant.openModal': () => openAddParticipantModal(),
    'participant.closeModal': () => closeAddParticipantModal(),
    'participant.rename': (target) => openRenameModal(target),
    'participant.closeRename': () => closeRenameModal(),
    'participant.delete': (target) => deleteParticipant(target),
    'edit.toggle': (target) => toggleEdit(target),
    'location.delete': (target) => deleteLocation(target),
    'menu.delete': (target) => deleteMenu(target),
    'time-slot.delete': (target) => deleteTimeSlot(target),
    'link.copy': () => copyLink(),
    'share.kakao': () => shareKakao(),
    'summary.focus': () => focusBestDay(),
    'summary.share': () => shareSummaryResult(),
    'cta.create': () => openCreateFromCta(),
    'cta.dismiss': () => dismissCreateCta(),
    'location.add': () => addLocation(),
    'location.vote': (target) => voteLocation(target),
    'menu.add': () => addMenu(),
    'menu.vote': (target) => voteMenu(target),
    'time.add': () => addTimeSlot(),
    'time.vote': (target) => voteTimeSlot(target),
    'description.edit': () => openDescriptionEditor(),
    'description.cancel': () => closeDescriptionEditor(),
    'description.save': () => saveDescription(),
    'onboarding.dismiss': () => {
        setBannerOpen(false);
        lsSet(ONBOARDING_DISMISSED_KEY, 'true');
        document.getElementById('onboardingHelpToggle')?.focus();
    },
    'onboarding.show': () => {
        setBannerOpen(true);
        lsRemove(ONBOARDING_DISMISSED_KEY);
    }
};

function dispatch(event) {
    const target = event.target.closest('[data-action]');
    if (!target) return;
    const action = actions[target.dataset.action];
    if (!action) return;
    event.preventDefault();
    action(target);
}

function closeModalOnEscape(event) {
    if (event.key !== 'Escape' || event.isComposing) return;
    if (document.querySelector('#addParticipantModal.show')) closeAddParticipantModal();
    else if (document.querySelector('#renameParticipantModal.show')) closeRenameModal();
}

document.addEventListener('DOMContentLoaded', () => {
    renderCalendar();
    bindParticipantForm();
    bindRenameForm();
    bindVotingInputs();
    initTimeSlots();
    initOnboardingBanner();
    initDescription();
    initShare();
    renderSummary();
    restoreParticipant();
    bindUnloadGuard();
    document.addEventListener('click', dispatch);
    document.addEventListener('keydown', closeModalOnEscape);
});
