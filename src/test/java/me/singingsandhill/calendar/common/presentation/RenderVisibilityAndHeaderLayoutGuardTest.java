package me.singingsandhill.calendar.common.presentation;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * AdSense·LCP·반응형 렌더링 회귀 가드:
 * 1) 초기 렌더에서 .fade-in-up / .animate-on-scroll 이 콘텐츠를 opacity: 0 으로 숨기지 않는다.
 * 2) 태블릿 중간 폭(~862px)에서 전역 헤더가 줄바꿈·겹침 없이 1024px 브레이크포인트로 햄버거 전환된다.
 */
class RenderVisibilityAndHeaderLayoutGuardTest {

    @Test
    @DisplayName("초기 렌더 가시성: style.css 의 .fade-in-up·.animate-on-scroll 은 opacity: 0 숨김을 두지 않고 animations.js 는 스크롤 숨김을 수행하지 않는다")
    void initialRenderDoesNotHideContentWithOpacityZero() throws Exception {
        String css = readClasspath("static/css/style.css");
        String animationsJs = readClasspath("static/js/animations.js");

        assertRuleHasNoOpacityZero(css, "(?:\\.fade-in-up|\\.animate-on-scroll)[^{]*\\{([^}]*)\\}",
                ".fade-in-up / .animate-on-scroll");
        assertThat(css)
                .as(".fade-in-up 과 .animate-on-scroll 규칙이 명시적으로 존재하고 opacity: 1 이어야 한다")
                .containsPattern("\\.fade-in-up[^{]*\\{[^}]*opacity:\\s*1")
                .containsPattern("\\.animate-on-scroll[^{]*\\{[^}]*opacity:\\s*1");

        assertThat(animationsJs)
                .as("홈 오버레이 스크롤 효과는 유지해야 한다")
                .contains("initNavbarScroll")
                .as("본문을 스크롤 전까지 숨기는 IntersectionObserver 는 제거한다")
                .doesNotContain("IntersectionObserver")
                .doesNotContain("animate-on-scroll");
    }

    @Test
    @DisplayName("헤더 반응형: 1024px 이하에서 햄버거·빠른 카카오·언어 토글이 함께 전환되고 데스크톱 링크는 줄바꿈되지 않는다")
    void headerUses1024pxDrawerBreakpointAndNoWrapLinks() throws Exception {
        String css = readClasspath("static/css/style.css");
        String navbarJs = readClasspath("static/js/navbar.js");

        assertThat(css)
                .as("로고·메뉴 링크·카카오 버튼은 데스크톱에서 줄바꿈되지 않아야 한다")
                .containsPattern("\\.logo\\s*\\{[^}]*white-space:\\s*nowrap")
                .containsPattern("\\.nav-link\\s*\\{[^}]*white-space:\\s*nowrap")
                .containsPattern("\\.btn-kakao\\s*\\{[^}]*white-space:\\s*nowrap");

        assertThat(css)
                .as("네비게이션 드로어 전환은 1024px 브레이크포인트를 사용한다")
                .containsPattern("@media\\s*\\(max-width:\\s*1024px\\)\\s*\\{[^@]*\\.navbar-toggle\\s*\\{[^}]*display:\\s*flex")
                .containsPattern("@media\\s*\\(max-width:\\s*1024px\\)\\s*\\{[^@]*\\.lang-toggle\\s*\\{")
                .containsPattern("@media\\s*\\(max-width:\\s*1024px\\)\\s*\\{[^@]*\\.nav-kakao-quick\\s*\\{[^}]*display:\\s*inline-flex");

        assertThat(navbarJs)
                .as("navbar.js 리사이즈 닫힘 기준도 1024px 와 일치해야 한다")
                .contains("window.innerWidth > 1024")
                .doesNotContain("window.innerWidth > 768");
    }

    private static void assertRuleHasNoOpacityZero(String css, String regex, String label) {
        Matcher matcher = Pattern.compile(regex, Pattern.DOTALL).matcher(css);
        while (matcher.find()) {
            assertThat(matcher.group(1))
                    .as("%s 규칙에 초기 opacity: 0 숨김이 없어야 한다", label)
                    .doesNotContainPattern("opacity\\s*:\\s*0\\b");
        }
    }

    private static String readClasspath(String path) throws Exception {
        return new String(new ClassPathResource(path).getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }
}
