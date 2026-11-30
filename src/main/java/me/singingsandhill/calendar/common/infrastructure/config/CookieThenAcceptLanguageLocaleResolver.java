package me.singingsandhill.calendar.common.infrastructure.config;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.LocaleResolver;

import java.util.List;
import java.util.Locale;

/**
 * Locale resolution order (ADR common/i18n/0001, common/i18n/0004):
 *   0. Cached request attribute set earlier in the same request (?lang=xx)
 *   1. Cookie "lang" (ko | en)
 *   2. Accept-Language header — ONLY for /api/** endpoints (Apps-in-Toss mini-app validation i18n)
 *   3. Default: ko
 *
 * HTML pages intentionally ignore Accept-Language so English-locale browsers and crawlers
 * (Googlebot / AdSense reviewers) requesting bare Korean canonical URLs always receive
 * Korean content with index,follow and self-canonical rather than noindex or ?lang=en canonical.
 *
 * When setLocale() is called (by LocaleChangeInterceptor via ?lang=xx),
 * the chosen locale is persisted in a cookie for 1 year.
 */
public class CookieThenAcceptLanguageLocaleResolver implements LocaleResolver {

    private static final String COOKIE_NAME = "lang";
    private static final String CURRENT_LOCALE_ATTR =
            CookieThenAcceptLanguageLocaleResolver.class.getName() + ".LOCALE";
    private static final int COOKIE_MAX_AGE = 60 * 60 * 24 * 365;
    private static final List<String> SUPPORTED = List.of("ko", "en");

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        // 0. Locale switched earlier in this same request (set by LocaleChangeInterceptor)
        Object cached = request.getAttribute(CURRENT_LOCALE_ATTR);
        if (cached instanceof Locale l) {
            return l;
        }

        // 1. Cookie
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie c : cookies) {
                if (COOKIE_NAME.equals(c.getName()) && SUPPORTED.contains(c.getValue())) {
                    return Locale.forLanguageTag(c.getValue());
                }
            }
        }

        // 2. Accept-Language header — REST API (/api/**) only; HTML pages default to Korean
        if (isApiRequest(request)) {
            String header = request.getHeader("Accept-Language");
            if (header != null && !header.isBlank()) {
                try {
                    for (Locale.LanguageRange range : Locale.LanguageRange.parse(header)) {
                        String lang = range.getRange().toLowerCase();
                        String primary = lang.contains("-") ? lang.split("-")[0] : lang;
                        if (SUPPORTED.contains(primary)) {
                            return Locale.forLanguageTag(primary);
                        }
                    }
                } catch (IllegalArgumentException ignored) {
                    // malformed Accept-Language header — fall through to default
                }
            }
        }

        // 3. Default: Korean
        return Locale.KOREAN;
    }

    private boolean isApiRequest(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri != null && uri.startsWith("/api/");
    }

    @Override
    public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale locale) {
        String lang = (locale != null && SUPPORTED.contains(locale.getLanguage()))
                ? locale.getLanguage() : "ko";
        Locale resolved = Locale.forLanguageTag(lang);
        request.setAttribute(CURRENT_LOCALE_ATTR, resolved);

        Cookie cookie = new Cookie(COOKIE_NAME, lang);
        cookie.setMaxAge(COOKIE_MAX_AGE);
        cookie.setPath("/");
        cookie.setAttribute("SameSite", "Lax");
        response.addCookie(cookie);
    }
}
