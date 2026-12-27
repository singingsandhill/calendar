package me.singingsandhill.calendar.stock.application.bar;

import me.singingsandhill.calendar.stock.application.service.UniverseBuilder;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarRepository;
import me.singingsandhill.calendar.stock.domain.bar.UniverseDayEntry;
import me.singingsandhill.calendar.stock.domain.stock.Stock;
import me.singingsandhill.calendar.stock.domain.stock.StockRepository;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisDailyPriceResponse;
import me.singingsandhill.calendar.stock.infrastructure.config.StockBarProperties;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 유니버스 기록·분봉 대상 선정 (ADR stock/observability/0005).
 */
class UniverseDayRecorderTest {

    private static final LocalDate D1 = LocalDate.of(2026, 12, 22);
    private static final LocalDate D2 = LocalDate.of(2026, 12, 23);

    private final KoreaInvestmentApiClient api = mock(KoreaInvestmentApiClient.class);
    private final MinuteBarRepository repo = mock(MinuteBarRepository.class);
    private final StockRepository stockRepo = mock(StockRepository.class);
    private final UniverseBuilder universeBuilder = mock(UniverseBuilder.class);
    private final StockProperties stockProps = new StockProperties();
    private final StockBarProperties barProps = new StockBarProperties();
    private final UniverseDayRecorder recorder =
        new UniverseDayRecorder(api, repo, stockRepo, universeBuilder, stockProps, barProps);

    private static KisDailyPriceResponse day(String ymd, String open, String close) {
        return new KisDailyPriceResponse(ymd, new BigDecimal(open), null, null, new BigDecimal(close),
            0L, null, null, null, null);
    }

    @Test
    @DisplayName("시가 갭은 그날 시가와 직전 거래일 종가로 계산한다 (주말을 건너뛴다)")
    void openGapUsesPreviousTradingDay() {
        TreeMap<LocalDate, KisDailyPriceResponse> chart = new TreeMap<>();
        chart.put(LocalDate.of(2026, 12, 18), day("20261218", "990", "1000"));
        chart.put(LocalDate.of(2026, 12, 21), day("20261221", "1030", "1040"));

        assertThat(UniverseDayRecorder.openGapPercent(chart, LocalDate.of(2026, 12, 21)))
            .isEqualByComparingTo("3.00");
        assertThat(UniverseDayRecorder.openGapPercent(chart, LocalDate.of(2026, 12, 18))).isNull();
        assertThat(UniverseDayRecorder.openGapPercent(null, D1)).isNull();
    }

    @Test
    @DisplayName("이미 기록된 날짜는 API 를 부르지 않는다")
    void recordedDaysAreSkipped() {
        when(repo.findUniverse(any())).thenReturn(List.of(new UniverseDayEntry(D1, "005930", "FALLBACK", null, false)));

        assertThat(recorder.recordMissing(List.of(D1, D2), new ApiPacer(0))).isZero();
        verify(api, never()).getDailyChart(anyString(), any(), any());
    }

    @Test
    @DisplayName("종목마다 일봉은 한 번만 받아 여러 날짜의 갭을 채우고, 선정 종목·대용 ETF 출처를 남긴다")
    void oneChartCallPerCodeAcrossDays() {
        stockProps.getUniverse().setFallbackCodes(List.of("005930"));
        barProps.setProxyCodes(List.of("069500"));
        when(repo.findUniverse(any())).thenReturn(List.of());
        when(universeBuilder.peek(any())).thenReturn(Optional.empty());
        Stock screened = new Stock("123456", "테스트", D2);
        when(stockRepo.findByTradingDate(D1)).thenReturn(List.of());
        when(stockRepo.findByTradingDate(D2)).thenReturn(List.of(screened));
        List<KisDailyPriceResponse> chart = List.of(
            day("20261219", "1000", "1000"), day("20261222", "1010", "1020"), day("20261223", "1040", "1030"));
        when(api.getDailyChart(anyString(), any(), any())).thenReturn(chart);

        int recorded = recorder.recordMissing(List.of(D1, D2), new ApiPacer(0));

        assertThat(recorded).isEqualTo(2);
        verify(api, times(3)).getDailyChart(anyString(), any(), any()); // 069500, 005930, 123456 각 1회
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UniverseDayEntry>> saved = ArgumentCaptor.forClass(List.class);
        verify(repo, times(2)).saveUniverse(saved.capture());
        List<UniverseDayEntry> d2 = saved.getAllValues().get(1);
        assertThat(d2).extracting(UniverseDayEntry::stockCode).containsExactly("069500", "005930", "123456");
        assertThat(d2).filteredOn(e -> e.stockCode().equals("123456")).singleElement().satisfies(e -> {
            assertThat(e.source()).isEqualTo(UniverseDayRecorder.SOURCE_SCREENED);
            assertThat(e.selected()).isTrue();
            assertThat(e.gapPercent()).isEqualByComparingTo("1.96"); // 1040/1020-1
        });
    }

    @Test
    @DisplayName("분봉 대상 = 대용 ETF ∪ 선정 종목 ∪ 시가 갭 floor-gap(0.5%) 이상")
    void targetsUseFloorGapAndSelection() {
        barProps.setProxyCodes(List.of("069500"));
        stockProps.getScreening().setFloorGapPercent(new BigDecimal("0.5"));
        when(repo.findUniverse(D1)).thenReturn(List.of(
            new UniverseDayEntry(D1, "069500", "PROXY", new BigDecimal("0.1"), false),
            new UniverseDayEntry(D1, "000001", "FALLBACK", new BigDecimal("0.49"), false),
            new UniverseDayEntry(D1, "000002", "FALLBACK", new BigDecimal("0.50"), false),
            new UniverseDayEntry(D1, "000003", "RANK", null, true),
            new UniverseDayEntry(D1, "000004", "RANK", null, false)));

        assertThat(recorder.targetsFor(D1)).containsExactly("069500", "000002", "000003");
    }
}
