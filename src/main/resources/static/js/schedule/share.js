// 카카오톡 공유·결과 보내기 (docs/seo/2026-12-19-kakao-share-feasibility.md)
// 키가 없거나 SDK 를 못 불러오면(차단·오프라인) 버튼을 숨긴 채 두고 링크 복사만 남긴다.
import { schedule, messages } from './state.js';
import { pushLinkShared } from './utils.js';

const data = window.SCHEDULE_DATA;

function pageUrl() {
    return window.location.origin + window.location.pathname;
}

// 서버 og:description 과 같은 규칙 — 공백을 접고 80자에서 자른다 (SeoService.previewText)
function previewText(text) {
    const oneLine = (text || '').replace(/\s+/g, ' ').trim();
    return oneLine.length <= 80 ? oneLine : oneLine.slice(0, 79) + '…';
}

function isTouchDevice() {
    return window.matchMedia && window.matchMedia('(pointer: coarse)').matches;
}

function kakaoReady() {
    if (!data.kakaoJavascriptKey || !window.Kakao) return false;
    try {
        if (!window.Kakao.isInitialized()) window.Kakao.init(data.kakaoJavascriptKey);
        return window.Kakao.isInitialized();
    } catch (e) {
        return false;
    }
}

export function initShare() {
    const kakaoBtn = document.getElementById('kakaoShareBtn');
    if (!kakaoBtn || !kakaoReady()) return;
    kakaoBtn.hidden = false;
    // 모바일은 카카오가 먼저, PC 는 링크 복사가 먼저 — PC 카톡 공유는 카카오 로그인 창을 거쳐 더 번거롭다
    const copyBtn = document.querySelector('.copy-link-btn');
    if (copyBtn && !isTouchDevice()) copyBtn.after(kakaoBtn);
}

export function shareKakao() {
    if (!kakaoReady()) return;
    const url = pageUrl();
    const title = messages.shareTitleTemplate
        .replace('{0}', () => schedule.ownerId)
        .replace('{1}', schedule.year)
        .replace('{2}', schedule.month);
    window.Kakao.Share.sendDefault({
        objectType: 'feed',
        content: {
            title,
            description: previewText(data.shareDescription) || messages.shareDescription,
            imageUrl: window.location.origin + '/og-image.jpg',
            link: { mobileWebUrl: url, webUrl: url }
        },
        buttons: [{ title: messages.shareButton, link: { mobileWebUrl: url, webUrl: url } }]
    });
    pushLinkShared('kakao');
}

/** 결과 문장을 보낸다 — 모바일+SDK 는 카톡, 그 외는 클립보드에 문장+링크 복사. */
export function shareResult(text) {
    const url = pageUrl();
    if (isTouchDevice() && kakaoReady()) {
        window.Kakao.Share.sendDefault({
            objectType: 'text',
            text,
            link: { mobileWebUrl: url, webUrl: url },
            buttonTitle: messages.shareResultButton
        });
        pushLinkShared('kakao_result');
        return;
    }
    const full = text + '\n' + url;
    const done = () => {
        pushLinkShared('clipboard_result');
        window.toast.success(messages.resultCopied);
    };
    if (navigator.clipboard && window.isSecureContext) {
        navigator.clipboard.writeText(full).then(done).catch(() => prompt(messages.linkCopyPrompt, full));
    } else {
        prompt(messages.linkCopyPrompt, full);
    }
}
