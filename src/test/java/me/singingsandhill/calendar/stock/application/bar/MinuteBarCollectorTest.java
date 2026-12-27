package me.singingsandhill.calendar.stock.application.bar;

import me.singingsandhill.calendar.stock.domain.bar.BarFetchLog;
import me.singingsandhill.calendar.stock.domain.bar.BarFetchStatus;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBar;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarRepository;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisMinuteBar;
import me.singingsandhill.calendar.stock.infrastructure.config.StockBarProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 분봉 수집 중복 방지·호출 수 (ADR stock/observability/0005).
 */
class MinuteBarCollectorTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 23);
    private static final String YMD = "20261223";

    private final KoreaInvestmentApiClient api = mock(KoreaInvestmentApiClient.class);
    private final MinuteBarRepository repo = mock(MinuteBarRepository.class);
    private final StockBarProperties props = new StockBarProperties();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-23T06:40:00Z"), ZoneId.of("Asia/Seoul"));
    private final MinuteBarCollector collector = new MinuteBarCollector(api, repo, props, clock);
    private final ApiPacer pacer = new ApiPacer(0);

    /** from~to(포함) 분봉을 KIS 처럼 최신 시각부터 내려준다. */
    private static List<KisMinuteBar> rows(String date, LocalTime from, LocalTime to) {
        List<KisMinuteBar> rows = new ArrayList<>();
        for (LocalTime t = to; !t.isBefore(from); t = t.minusMinutes(1)) {
            rows.add(new KisMinuteBar(date, t.format(DateTimeFormatter.ofPattern("HHmmss")), 1000, 1010, 990, 1005, 100));
        }
        return rows;
    }

    @Test
    @DisplayName("120건이 꽉 차면 장 시작 쪽을 한 번 더 받아 09:00~11:30 151분을 중복 없이 합친다")
    void fetchesEarlierWindowAndMerges() {
        when(api.getMinuteBarsOfDay("005930", DAY, "113000"))
            .thenReturn(rows(YMD, LocalTime.of(9, 31), LocalTime.of(11, 30)));
        // 경계 09:30 은 일부러 한 분 겹치게 (09:00~09:31)
        when(api.getMinuteBarsOfDay("005930", DAY, "093000"))
            .thenReturn(rows(YMD, LocalTime.of(9, 0), LocalTime.of(9, 31)));

        MinuteBarCollector.FetchOutcome out = collector.fetchDay("005930", DAY, pacer);

        assertThat(out.status()).isEqualTo(BarFetchStatus.COMPLETE);
        assertThat(out.calls()).isEqualTo(2);
        assertThat(out.bars()).hasSize(151);
        assertThat(out.bars().get(0).minuteIdx()).isZero();
        assertThat(out.bars().get(150).minuteIdx()).isEqualTo(150);
    }

    @Test
    @DisplayName("첫 응답이 120건 미만이면 장 시작부터 다 온 것이라 두 번째 호출을 하지 않는다")
    void shortFirstResponseNeedsNoSecondCall() {
        when(api.getMinuteBarsOfDay("005930", DAY, "113000"))
            .thenReturn(rows(YMD, LocalTime.of(10, 0), LocalTime.of(11, 30)));

        MinuteBarCollector.FetchOutcome out = collector.fetchDay("005930", DAY, pacer);

        assertThat(out.calls()).isEqualTo(1);
        assertThat(out.status()).isEqualTo(BarFetchStatus.COMPLETE);
        verify(api, times(1)).getMinuteBarsOfDay(anyString(), any(), anyString());
    }

    @Test
    @DisplayName("다른 날짜 행과 창 밖(11:30 이후·09:00 이전) 행은 버린다")
    void dropsOtherDatesAndOutOfWindow() {
        List<KisMinuteBar> mixed = new ArrayList<>(rows(YMD, LocalTime.of(11, 0), LocalTime.of(11, 40)));
        mixed.addAll(rows("20261222", LocalTime.of(10, 0), LocalTime.of(10, 5)));
        mixed.add(new KisMinuteBar(YMD, "085900", 1000, 1000, 1000, 1000, 1));
        when(api.getMinuteBarsOfDay("005930", DAY, "113000")).thenReturn(mixed);

        MinuteBarCollector.FetchOutcome out = collector.fetchDay("005930", DAY, pacer);

        assertThat(out.bars()).allSatisfy(b -> {
            assertThat(b.tradeDate()).isEqualTo(DAY);
            assertThat(b.minuteIdx()).isBetween(0, 150);
        });
        assertThat(out.bars()).hasSize(31); // 11:00~11:30
    }

    @Test
    @DisplayName("첫 호출 실패는 FAILED, 두 번째만 실패하면 받은 만큼 PARTIAL, 빈 응답은 NO_DATA")
    void classifiesFailures() {
        when(api.getMinuteBarsOfDay("A00001", DAY, "113000")).thenReturn(null);
        assertThat(collector.fetchDay("A00001", DAY, pacer).status()).isEqualTo(BarFetchStatus.FAILED);

        when(api.getMinuteBarsOfDay("A00002", DAY, "113000"))
            .thenReturn(rows(YMD, LocalTime.of(9, 31), LocalTime.of(11, 30)));
        when(api.getMinuteBarsOfDay(eq("A00002"), eq(DAY), eq("093000"))).thenReturn(null);
        MinuteBarCollector.FetchOutcome partial = collector.fetchDay("A00002", DAY, pacer);
        assertThat(partial.status()).isEqualTo(BarFetchStatus.PARTIAL);
        assertThat(partial.bars()).hasSize(120);

        when(api.getMinuteBarsOfDay(eq("A00003"), eq(DAY), anyString())).thenReturn(List.of());
        assertThat(collector.fetchDay("A00003", DAY, pacer).status()).isEqualTo(BarFetchStatus.NO_DATA);
    }

    @Test
    @DisplayName("장부에 COMPLETE·NO_DATA 거나 시도 한도를 다 쓴 종목은 API 를 부르지 않는다")
    void settledLogsAreSkippedWithoutApiCalls() {
        LocalDateTime t = LocalDateTime.of(2026, 12, 23, 15, 40);
        when(repo.findFetchLogs(DAY, DAY)).thenReturn(List.of(
            new BarFetchLog(DAY, "000001", BarFetchStatus.COMPLETE, 151, 1, t),
            new BarFetchLog(DAY, "000002", BarFetchStatus.NO_DATA, 0, 1, t),
            new BarFetchLog(DAY, "000003", BarFetchStatus.FAILED, 0, 3, t)));

        MinuteBarCollector.CollectSummary s = collector.collect(DAY, List.of("000001", "000002", "000003"), pacer);

        assertThat(s.skipped()).isEqualTo(3);
        assertThat(s.calls()).isZero();
        verify(api, never()).getMinuteBarsOfDay(anyString(), any(), anyString());
        verify(repo, never()).replaceDay(any(), anyString(), any(), any());
    }

    @Test
    @DisplayName("FAILED 는 시도 횟수를 하나 올려 다시 받고, 성공하면 종목·날짜 단위 교체로 저장한다")
    void failedIsRetriedAndReplacedAtomically() {
        LocalDateTime t = LocalDateTime.of(2026, 12, 22, 15, 40);
        when(repo.findFetchLogs(DAY, DAY)).thenReturn(List.of(
            new BarFetchLog(DAY, "005930", BarFetchStatus.FAILED, 0, 1, t)));
        when(api.getMinuteBarsOfDay("005930", DAY, "113000"))
            .thenReturn(rows(YMD, LocalTime.of(10, 0), LocalTime.of(11, 30)));

        MinuteBarCollector.CollectSummary s = collector.collect(DAY, List.of("005930"), pacer);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<MinuteBar>> bars = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<BarFetchLog> log = ArgumentCaptor.forClass(BarFetchLog.class);
        verify(repo).replaceDay(eq(DAY), eq("005930"), bars.capture(), log.capture());
        assertThat(bars.getValue()).hasSize(91);
        assertThat(log.getValue().status()).isEqualTo(BarFetchStatus.COMPLETE);
        assertThat(log.getValue().attempts()).isEqualTo(2);
        assertThat(s.complete()).isEqualTo(1);
        assertThat(s.rows()).isEqualTo(91);
    }

    @Test
    @DisplayName("시가·저가가 0 으로 온 행은 종가로 보정해 고가 ≥ 시가·종가 ≥ 저가를 지킨다")
    void normalizesMissingOpenLow() {
        List<MinuteBar> bars = MinuteBarCollector.toBars("005930", DAY,
            List.of(new KisMinuteBar(YMD, "100000", 0, 0, 0, 1000, 5)));
        assertThat(bars).singleElement().satisfies(b -> {
            assertThat(b.open()).isEqualTo(1000);
            assertThat(b.high()).isEqualTo(1000);
            assertThat(b.low()).isEqualTo(1000);
        });
    }
}
