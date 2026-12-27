package me.singingsandhill.calendar.datedate.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 일정 화면은 작성일·작성자가 있는 글이 아니라 서비스 화면이므로 og:type 은 website 다
 * (대시보드·로그인과 같은 값, 2026-12-25 SEO 점검).
 */
class ScheduleOgTypeTest {

    @AfterEach
    void tearDown() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("일정 화면 og:type 은 설명 유무와 로케일에 상관없이 website 다")
    void scheduleOgTypeIsWebsite() {
        ReloadableResourceBundleMessageSource ms = new ReloadableResourceBundleMessageSource();
        ms.setBasename("classpath:messages");
        ms.setDefaultEncoding("UTF-8");
        ms.setFallbackToSystemLocale(false);
        SeoService service = new SeoService(ms);
        ReflectionTestUtils.setField(service, "baseUrl", "https://example.test");

        for (Locale locale : new Locale[] { Locale.KOREAN, Locale.ENGLISH }) {
            LocaleContextHolder.setLocale(locale);
            assertThat(service.getScheduleSeo("owner", 2026, 12, null).ogType()).isEqualTo("website");
            assertThat(service.getScheduleSeo("owner", 2026, 12, "연말 모임").ogType()).isEqualTo("website");
        }
    }
}
