package me.singingsandhill.calendar.stock.application.bar;

import me.singingsandhill.calendar.stock.domain.bar.MinuteBarRepository;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.config.StockBarProperties;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 백필 거절 규칙과 거래일 계산 (ADR stock/observability/0005).
 */
class MinuteBarJobServiceTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final KoreaInvestmentApiClient api = mock(KoreaInvestmentApiClient.class);
    private final StockProperties stockProps = new StockProperties();

    private MinuteBarJobService serviceAt(LocalDateTime now) {
        Clock clock = Clock.fixed(now.atZone(KST).toInstant(), KST);
        when(api.isConfigured()).thenReturn(true);
        return new MinuteBarJobService(mock(MinuteBarCollector.class), mock(UniverseDayRecorder.class),
            mock(MinuteBarRepository.class), api, stockProps, new StockBarProperties(), clock);
    }

    @Test
    @DisplayName("거래일 장중(08:00~15:35)에는 백필을 거절한다")
    void rejectsDuringMarketHours() {
        MinuteBarJobService s = serviceAt(LocalDateTime.of(2026, 12, 23, 10, 0));
        assertThatThrownBy(() -> s.startBackfill(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 22)))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("장중");
    }

    @Test
    @DisplayName("오늘을 15:35 전에 포함하거나 미래·1년 초과 기간이면 거절한다")
    void rejectsInvalidRanges() {
        MinuteBarJobService s = serviceAt(LocalDateTime.of(2026, 12, 23, 7, 0));
        assertThatThrownBy(() -> s.startBackfill(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 23)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.startBackfill(LocalDate.of(2025, 11, 1), LocalDate.of(2026, 12, 22)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.startBackfill(LocalDate.of(2026, 12, 22), LocalDate.of(2026, 12, 1)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("주말·휴장일은 장중 가드와 거래일 목록에서 빠진다")
    void weekendsAndHolidaysAreNotTradingDays() {
        stockProps.getTrading().setHolidays(List.of("2026-12-25"));
        MinuteBarJobService s = serviceAt(LocalDateTime.of(2026, 12, 26, 10, 0)); // 토요일

        assertThat(s.inMarketGuard(LocalDateTime.of(2026, 12, 26, 10, 0))).isFalse();
        assertThat(s.inMarketGuard(LocalDateTime.of(2026, 12, 25, 10, 0))).isFalse();
        assertThat(s.tradingDaysBetween(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 28)))
            .containsExactly(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 28));
        assertThat(s.previousTradingDays(LocalDate.of(2026, 12, 28), 2))
            .containsExactly(LocalDate.of(2026, 12, 23), LocalDate.of(2026, 12, 24));
    }
}
