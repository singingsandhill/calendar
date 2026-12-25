/**
 * Navbar scroll effect — 투명 오버레이 헤더(.navbar-minimal)를 스크롤 시 흰 배경으로 전환한다.
 * 본문 섹션은 초기 렌더 가시성·LCP·크롤러 스냅샷 보호를 위해 스크롤 숨김(opacity: 0)을 사용하지 않는다.
 */

document.addEventListener('DOMContentLoaded', () => {
    initNavbarScroll();
});

/**
 * Navbar scroll effect - transparent to solid background
 */
function initNavbarScroll() {
    const navbar = document.getElementById('navbarMinimal');
    if (!navbar) return;

    const scrollThreshold = 50;

    function handleScroll() {
        if (window.scrollY > scrollThreshold) {
            navbar.classList.add('scrolled');
        } else {
            navbar.classList.remove('scrolled');
        }
    }

    // Initial check
    handleScroll();

    // Throttled scroll handler
    let ticking = false;
    window.addEventListener('scroll', () => {
        if (!ticking) {
            window.requestAnimationFrame(() => {
                handleScroll();
                ticking = false;
            });
            ticking = true;
        }
    }, { passive: true });
}
