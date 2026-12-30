package me.singingsandhill.calendar.stock.application.replay;


import me.singingsandhill.calendar.stock.domain.bar.MinuteBar;
import me.singingsandhill.calendar.stock.domain.bar.UniverseDayEntry;
import me.singingsandhill.calendar.stock.domain.position.StockCloseReason;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 리플레이 엔진 시나리오 (ADR stock/observability/0005).
 */
class StockReplayEngineTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 23);

    /** 분 → 가격(시·고·저·종 동일한 평평한 분봉). 지정 안 한 분은 직전 가격 유지. */
    private static List<MinuteBar> flat(String code, TreeMap<Integer, Integer> path) {
        List<MinuteBar> bars = new ArrayList<>();
        int price = path.firstEntry().getValue();
        for (int m = 0; m <= 150; m++) {
            Integer p = path.get(m);
            if (p != null) {
                price = p;
            }
            bars.add(new MinuteBar(DAY, code, m, price, price, price, price, 1000));
        }
        return bars;
    }

    private static TreeMap<Integer, Integer> gapPullbackThen(int afterEntry) {
        TreeMap<Integer, Integer> path = new TreeMap<>();
        path.put(0, 10000);
        path.put(10, 10200);
        path.put(19, 10300);   // 09:19 당일 고가
        path.put(21, 10140);   // 09:21 고점 -1.55% → 눌림 시작
        path.put(22, 10100);   // 저점
        path.put(25, 10160);   // 09:25 저점 +0.59% 반등, 눌림 4분 → ENTRY_READY
        path.put(26, 10160);   // 09:26 시가 체결
        path.put(30, afterEntry);
        return path;
    }

    private static StockReplayConfig config() {
        StockProperties p = new StockProperties();
        p.getEntry().setBounceThresholdPercent(new BigDecimal("0.5"));
        return StockReplayConfig.from("test", p);
    }

    private static StockReplayEngine.DayInput input(List<MinuteBar> bars, String... codes) {
        List<UniverseDayEntry> universe = new ArrayList<>();
        for (String c : codes) {
            universe.add(new UniverseDayEntry(DAY, c, "SCREENED", new BigDecimal("1.20"), true));
        }
        return new StockReplayEngine.DayInput(DAY, bars, universe, Map.of());
    }

    @Test
    @DisplayName("갭 → 고점 → 눌림 4분 → 0.5% 반등이면 다음 분봉 시가+슬리피지로 진입하고, 손절선을 뚫으면 손절가 근처에서 청산")
    void entersAfterBounceAndStopsOut() {
        List<StockReplayEngine.ReplayTrade> trades = StockReplayEngine.runDay(
            input(flat("005930", gapPullbackThen(9950)), "005930"), config());

        assertThat(trades).singleElement().satisfies(t -> {
            assertThat(t.entryTime()).isEqualTo(LocalTime.of(9, 26));
            assertThat(t.entryPrice()).isEqualByComparingTo("10190");    // 10160 × 1.002 → 10원 단위 올림
            assertThat(t.closeReason()).isEqualTo(StockCloseReason.STOP_LOSS);
            assertThat(t.exitTime()).isEqualTo(LocalTime.of(9, 30));
            // 손절가 max(10100×0.99, 10190×0.98)=9999 를 위에서 뚫음 → 9999 기준 −0.2% → 10원 내림
            assertThat(t.exits().get(0).price()).isEqualByComparingTo("9970");
            assertThat(t.realizedPnl()).isNegative();
        });
    }

    @Test
    @DisplayName("손절도 익절도 없으면 최종 청산 시각 분봉 종가로 TIME_EXIT")
    void timeExitAtFinalBar() {
        List<StockReplayEngine.ReplayTrade> trades = StockReplayEngine.runDay(
            input(flat("005930", gapPullbackThen(10200)), "005930"), config());

        assertThat(trades).singleElement().satisfies(t -> {
            assertThat(t.closeReason()).isEqualTo(StockCloseReason.TIME_EXIT);
            assertThat(t.exitTime()).isEqualTo(LocalTime.of(11, 20));
        });
    }

    @Test
    @DisplayName("일일 손절 한도 1이면 첫 손절 뒤 같은 날 다른 종목은 진입하지 않는다")
    void dailyStopLimitBlocksLaterEntries() {
        List<MinuteBar> bars = new ArrayList<>(flat("000001", gapPullbackThen(9950)));
        TreeMap<Integer, Integer> later = new TreeMap<>();
        gapPullbackThen(10500).forEach((m, p) -> later.put(m + 20, p)); // 20분 늦은 같은 패턴
        later.put(0, 10000);
        bars.addAll(flat("000002", later));

        StockReplayConfig c = config().withDailyStopLimit(1);
        List<StockReplayEngine.ReplayTrade> trades = StockReplayEngine.runDay(input(bars, "000001", "000002"), c);

        assertThat(trades).extracting(StockReplayEngine.ReplayTrade::stockCode).containsExactly("000001");
    }

    @Test
    @DisplayName("선정 종목만 모드가 아니면 갭 범위로 후보를 고른다")
    void gapRangeUniverse() {
        StockReplayConfig c = config().withUniverse(false, new BigDecimal("1.0"), new BigDecimal("10.0"));
        assertThat(StockReplayEngine.isCandidate(
            new UniverseDayEntry(DAY, "A", "RANK", new BigDecimal("1.0"), false), c)).isTrue();
        assertThat(StockReplayEngine.isCandidate(
            new UniverseDayEntry(DAY, "B", "RANK", new BigDecimal("0.9"), true), c)).isFalse();
        assertThat(StockReplayEngine.isCandidate(
            new UniverseDayEntry(DAY, "C", "RANK", null, true), c)).isFalse();
    }

    @Test
    @DisplayName("분봉 안 틱 순서: 양봉 시가→저가→고가→종가, 음봉 시가→고가→저가→종가")
    void intraBarTickOrder() {
        MinuteBar up = new MinuteBar(DAY, "A", 0, 100, 110, 95, 105, 1);
        MinuteBar down = new MinuteBar(DAY, "A", 1, 105, 110, 95, 100, 1);
        assertThat(List.of(StockReplayEngine.tick(up, 0), StockReplayEngine.tick(up, 1),
            StockReplayEngine.tick(up, 2), StockReplayEngine.tick(up, 3))).containsExactly(100, 95, 110, 105);
        assertThat(List.of(StockReplayEngine.tick(down, 0), StockReplayEngine.tick(down, 1),
            StockReplayEngine.tick(down, 2), StockReplayEngine.tick(down, 3))).containsExactly(105, 110, 95, 100);
    }
}
