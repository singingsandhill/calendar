package me.singingsandhill.calendar.common.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;

import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CookieThenAcceptLanguageLocaleResolverTest {

    private CookieThenAcceptLanguageLocaleResolver resolver;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        resolver = new CookieThenAcceptLanguageLocaleResolver();
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
    }

    @Test
    @DisplayName("No cookie and no Accept-Language → Korean fallback")
    void resolveLocale_defaultsToKorean() {
        request.setRequestURI("/");
        assertThat(resolver.resolveLocale(request).getLanguage()).isEqualTo("ko");
    }

    @Test
    @DisplayName("HTML 페이지는 Accept-Language 'en-US' 여도 쿠키가 없으면 한국어(ko)를 유지한다 (ADR common/i18n/0004)")
    void resolveLocale_ignoresAcceptLanguage_onHtmlPages() {
        for (String uri : java.util.List.of(
                "/", "/about", "/guides", "/guides/how-to-pick-a-date",
                "/use-cases/friend-meetup", "/tools/date-diff", "/insights/trends")) {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.setRequestURI(uri);
            req.addHeader("Accept-Language", "en-US,en;q=0.9");

            assertThat(resolver.resolveLocale(req).getLanguage())
                    .as("HTML path %s with Accept-Language: en-US should stay ko", uri)
                    .isEqualTo("ko");
        }
    }

    @Test
    @DisplayName("/api/** 요청은 쿠키가 없을 때 Accept-Language 'en-US' 를 존중한다 (앱인토스 미니앱 검증 메시지 i18n)")
    void resolveLocale_usesAcceptLanguage_onApiRequestWhenNoCookie() {
        request.setRequestURI("/api/owners/test-user/schedules/2026/11");
        request.addHeader("Accept-Language", "en-US,en;q=0.9");

        assertThat(resolver.resolveLocale(request).getLanguage()).isEqualTo("en");
    }

    @Test
    @DisplayName("Cookie 'lang=en' beats Accept-Language 'ko'")
    void resolveLocale_cookieTakesPrecedenceOverAcceptLanguage() {
        request.setRequestURI("/");
        request.setCookies(new Cookie("lang", "en"));
        request.addHeader("Accept-Language", "ko-KR,ko;q=0.9");

        assertThat(resolver.resolveLocale(request).getLanguage()).isEqualTo("en");
    }

    @Test
    @DisplayName("Unsupported cookie value → HTML 은 ko 폴백, /api/** 는 Accept-Language 폴백")
    void resolveLocale_ignoresUnsupportedCookieValue() {
        MockHttpServletRequest htmlReq = new MockHttpServletRequest();
        htmlReq.setRequestURI("/guides/how-to-pick-a-date");
        htmlReq.setCookies(new Cookie("lang", "fr"));
        htmlReq.addHeader("Accept-Language", "en");
        assertThat(resolver.resolveLocale(htmlReq).getLanguage()).isEqualTo("ko");

        MockHttpServletRequest apiReq = new MockHttpServletRequest();
        apiReq.setRequestURI("/api/owners/test/schedules/2026/11");
        apiReq.setCookies(new Cookie("lang", "fr"));
        apiReq.addHeader("Accept-Language", "en");
        assertThat(resolver.resolveLocale(apiReq).getLanguage()).isEqualTo("en");
    }

    @Test
    @DisplayName("setLocale writes cookie with 1-year max-age, path /, SameSite=Lax")
    void setLocale_writesPersistentCookie() {
        resolver.setLocale(request, response, Locale.ENGLISH);

        Cookie cookie = response.getCookie("lang");
        assertThat(cookie).isNotNull();
        assertThat(cookie.getValue()).isEqualTo("en");
        assertThat(cookie.getMaxAge()).isEqualTo(60 * 60 * 24 * 365);
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
    }

    @Test
    @DisplayName("setLocale caches locale on current request (LocaleChangeInterceptor round-trip)")
    void setLocale_cachesOnRequest_soSameRequestResolvesNewLocale() {
        request.setCookies(new Cookie("lang", "ko"));

        resolver.setLocale(request, response, Locale.ENGLISH);

        assertThat(resolver.resolveLocale(request).getLanguage()).isEqualTo("en");
    }

    @Test
    @DisplayName("Unsupported locale passed to setLocale → defaults to ko cookie")
    void setLocale_fallsBackToKorean_forUnsupportedLocale() {
        resolver.setLocale(request, response, Locale.FRENCH);

        Cookie cookie = response.getCookie("lang");
        assertThat(cookie).isNotNull();
        assertThat(cookie.getValue()).isEqualTo("ko");
    }
}
