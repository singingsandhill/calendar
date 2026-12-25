package me.singingsandhill.calendar.datedate.domain.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import me.singingsandhill.calendar.datedate.presentation.dto.response.MenuResponse;

class MenuTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "https://example.com",
            "http://example.com/menu?id=1",
            "HTTPS://naver.me/abc123",
            "https://map.naver.com/p/search/강남맛집",
            "  https://example.com/trimmed  "
    })
    @DisplayName("생성 시 http/https URL 은 공백 정리 후 허용된다")
    void create_acceptsHttpAndHttpsUrls(String url) {
        Menu menu = new Menu(1L, "곱창", url);

        assertThat(menu.getUrl()).isEqualTo(url.trim());
        assertThat(menu.getSafeUrl()).isEqualTo(url.trim());
    }

    @Test
    @DisplayName("생성 시 null 또는 공백 URL 은 null 로 정규화된다")
    void create_normalizesBlankUrlToNull() {
        assertThat(new Menu(1L, "곱창", null).getUrl()).isNull();
        assertThat(new Menu(1L, "곱창", "").getUrl()).isNull();
        assertThat(new Menu(1L, "곱창", "   ").getUrl()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "javascript:alert(1)",
            "JAVASCRIPT:alert(1)",
            "data:text/html,<script>alert(1)</script>",
            "vbscript:msgbox(1)",
            "ftp://example.com/file",
            "//evil.example.com/path",
            "naver.me/abc123",
            "http://",
            "https:///no-host",
            "https://example.com/with space"
    })
    @DisplayName("생성 시 http/https 이외 스킴이나 호스트 없는 URL 은 거부된다")
    void create_rejectsNonHttpSchemesAndInvalidUrls(String invalidUrl) {
        assertThatThrownBy(() -> new Menu(1L, "곱창", invalidUrl))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("영속화 복원 생성자는 기존 DB 의 비표준 URL 로 크래시하지 않고 safeUrl/MenuResponse 에서만 차단한다")
    void rehydrate_doesNotCrashOnLegacyUnsafeUrl_andRedactsInSafeUrl() {
        Menu legacy = new Menu(10L, 1L, "구메뉴", "javascript:alert(1)", List.of("철수"), LocalDateTime.now());

        assertThat(legacy.getSafeUrl()).isNull();
        assertThat(MenuResponse.from(legacy).url()).isNull();
    }
}
