package me.singingsandhill.calendar.stock.application.replay;

import me.singingsandhill.calendar.stock.domain.bar.MinuteBar;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarWindow;
import me.singingsandhill.calendar.stock.domain.bar.UniverseDayEntry;
import me.singingsandhill.calendar.stock.domain.position.ExitRules;
import me.singingsandhill.calendar.stock.domain.position.StockCloseReason;
import me.singingsandhill.calendar.stock.domain.position.StockPosition;
import me.singingsandhill.calendar.stock.domain.stock.EntryGate;
import me.singingsandhill.calendar.stock.domain.stock.PullbackStateMachine;
import me.singingsandhill.calendar.stock.domain.stock.Stock;
import me.singingsandhill.calendar.stock.domain.stock.StockProductType;
import me.singingsandhill.calendar.stock.domain.stock.StockState;
import me.singingsandhill.calendar.stock.domain.trade.KrxTickSize;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 분봉 리플레이 엔진 — 하루치 분봉을 시간순으로 흘려 운영과 같은 판정 함수
 * ({@link PullbackStateMachine}·{@link EntryGate}·{@link ExitRules}·{@link StockPosition})를 돌린다
 * (ADR stock/observability/0005).
 *
 * 가정:
 * <ul>
 *   <li>분봉 하나를 네 틱으로 본다: 양봉 시가→저가→고가→종가, 음봉 시가→고가→저가→종가.</li>
 *   <li>틱마다 운영 루프 순서대로 리스크(청산) → 상태 전이. ENTRY_READY 가 되면 다음 분봉 시가 + 슬리피지로 체결.</li>
 *   <li>손절·트레일링은 그 수준을 위에서 뚫고 내려온 틱이면 수준 가격, 시가부터 아래면 그 틱 가격에서 체결.</li>
 *   <li>체결강도·호가 불균형은 분봉에 없어 설정(assume*)대로 통과/실패로 본다.</li>
 *   <li>최종 청산 시각 분봉의 종가로 남은 포지션을 TIME_EXIT.</li>
 * </ul>
 */
public final class StockReplayEngine {

    private StockReplayEngine() {}

    public record DayInput(LocalDate date, List<MinuteBar> bars, List<UniverseDayEntry> universe,
                           Map<String, StockProductType> productTypes) {}

    public record ExitFill(LocalTime time, BigDecimal price, int quantity, StockCloseReason reason) {}

    public record ReplayTrade(
        LocalDate date,
        String stockCode,
        LocalTime entryTime,
        BigDecimal entryPrice,
        int quantity,
        LocalTime exitTime,
        StockCloseReason closeReason,
        BigDecimal realizedPnl,
        BigDecimal realizedPnlPercent,
        BigDecimal mfePercent,
        BigDecimal maePercent,
        List<ExitFill> exits
    ) {}

    private static final class Live {
        final String code;
        final MinuteBar[] bars;
        final Stock stock;
        final StockProductType type;
        BigDecimal dayHigh;
        StockPosition position;
        LocalTime entryTime;
        final List<ExitFill> exits = new ArrayList<>();

        Live(String code, MinuteBar[] bars, Stock stock, StockProductType type) {
            this.code = code;
            this.bars = bars;
            this.stock = stock;
            this.type = type;
        }
    }

    public static List<ReplayTrade> runDay(DayInput in, StockReplayConfig c) {
        Map<String, MinuteBar[]> byCode = new LinkedHashMap<>();
        for (MinuteBar b : in.bars()) {
            byCode.computeIfAbsent(b.stockCode(), k -> new MinuteBar[MinuteBarWindow.SIZE])[b.minuteIdx()] = b;
        }

        List<Live> lives = new ArrayList<>();
        for (UniverseDayEntry e : in.universe()) {
            MinuteBar[] bars = byCode.get(e.stockCode());
            if (bars == null || !isCandidate(e, c)) {
                continue;
            }
            MinuteBar first = firstBar(bars);
            if (first == null) {
                continue;
            }
            Stock stock = new Stock(e.stockCode(), e.stockCode(), in.date());
            stock.setOpenPrice(BigDecimal.valueOf(first.open()));
            stock.setGapPercent(e.gapPercent());
            StockProductType type = in.productTypes() != null ? in.productTypes().get(e.stockCode()) : null;
            lives.add(new Live(e.stockCode(), bars, stock, type));
        }

        int startIdx = MinuteBarWindow.indexOf(c.tradingLoopStart());
        int endIdx = MinuteBarWindow.indexOf(c.finalExit());
        // 루프 시작 전 고가는 거래소 당일고가(stck_hgpr)로만 보인다 → 분봉 고가 누적
        for (Live l : lives) {
            for (int m = 0; m < startIdx; m++) {
                if (l.bars[m] != null) {
                    l.dayHigh = max(l.dayHigh, BigDecimal.valueOf(l.bars[m].high()));
                }
            }
        }

        List<ReplayTrade> trades = new ArrayList<>();
        BigDecimal[] cash = {c.paperCash()};
        int[] stopsToday = {0};

        for (int m = startIdx; m <= endIdx; m++) {
            LocalTime time = MinuteBarWindow.timeOf(m);

            // 1) 직전 분에 ENTRY_READY 가 된 종목 — 이번 분봉 시가로 체결
            for (Live l : lives) {
                if (l.stock.getState() == StockState.ENTRY_READY && l.position == null && l.bars[m] != null) {
                    tryEnter(l, BigDecimal.valueOf(l.bars[m].open()), time, in.date(), c, lives, cash, stopsToday[0]);
                }
            }

            // 2) 틱 네 개 — 운영 루프 순서: 청산 판정 → 상태 전이
            for (int k = 0; k < 4; k++) {
                for (Live l : lives) {
                    MinuteBar bar = l.bars[m];
                    if (bar == null) {
                        continue;
                    }
                    BigDecimal price = BigDecimal.valueOf(tick(bar, k));
                    BigDecimal prev = k > 0 ? BigDecimal.valueOf(tick(bar, k - 1)) : previousClose(l.bars, m);
                    l.dayHigh = max(l.dayHigh, price);

                    if (l.position != null && l.position.hasRemainingQuantity()) {
                        processPosition(l, price, prev, time, c, cash, stopsToday, trades, in.date());
                    }
                    if (l.position == null) {
                        l.stock.updateCurrentPrice(price);
                        BigDecimal highCandidate = PullbackStateMachine.highCandidate(price, l.dayHigh);
                        PullbackStateMachine.Transition t = PullbackStateMachine.step(
                            l.stock, price, highCandidate, c.thresholds(), in.date().atTime(time));
                        if (t == PullbackStateMachine.Transition.BOUNCE_CONFIRMED) {
                            EntryGate.Decision d = EntryGate.evaluate(c.assumeStrengthPass(), c.assumeImbalancePass(),
                                l.stock.getPullbackStartAt(), in.date().atTime(time), c.gate());
                            if (d.accepted()) {
                                l.stock.markEntryReady();
                            }
                        }
                    }
                }
            }
        }

        // 3) 최종 청산
        for (Live l : lives) {
            if (l.position != null && l.position.hasRemainingQuantity()) {
                MinuteBar last = lastBarAtOrBefore(l.bars, endIdx);
                BigDecimal base = last != null ? BigDecimal.valueOf(last.close()) : l.position.getEntryPrice();
                sell(l, l.position.getRemainingQuantity(), base, StockCloseReason.TIME_EXIT, c.finalExit(), c, cash);
                trades.add(toTrade(l, in.date(), c.finalExit()));
            }
        }
        return trades;
    }

    private static void tryEnter(Live l, BigDecimal price, LocalTime time, LocalDate date, StockReplayConfig c,
                                 List<Live> lives, BigDecimal[] cash, int stopsToday) {
        long open = lives.stream().filter(x -> x.position != null && x.position.hasRemainingQuantity()).count();
        if (open >= c.maxPositions()) {
            return;
        }
        if (c.maxDailyStopLosses() > 0 && stopsToday >= c.maxDailyStopLosses()) {
            return;
        }
        BigDecimal fill = KrxTickSize.roundUp(price.multiply(BigDecimal.ONE.add(c.paperSlippageRate())), l.type);
        BigDecimal target = cash[0].multiply(c.positionSizeRatio()).min(c.maxPositionSize());
        int qty = target.divide(price, 0, RoundingMode.DOWN).intValue();
        int buyable = cash[0].divide(fill.multiply(BigDecimal.ONE.add(c.commissionRate())), 0, RoundingMode.DOWN).intValue();
        qty = Math.min(qty, buyable);
        if (qty <= 0) {
            return;
        }
        BigDecimal stop = StockPosition.resolveStopLossPrice(fill, l.stock.getPullbackLow(),
            c.pullbackStopBufferPercent(), c.maxStopLossPercent());
        l.position = StockPosition.open(l.code, date, fill, qty, stop, l.stock.getHighAfterOpen());
        l.entryTime = time;
        l.stock.markEntered(fill);
        cash[0] = cash[0].subtract(fill.multiply(BigDecimal.valueOf(qty)).multiply(BigDecimal.ONE.add(c.commissionRate())));
    }

    private static void processPosition(Live l, BigDecimal price, BigDecimal prev, LocalTime time, StockReplayConfig c,
                                        BigDecimal[] cash, int[] stopsToday, List<ReplayTrade> trades, LocalDate date) {
        StockPosition p = l.position;
        p.recordPriceExcursion(price);
        BigDecimal tax = c.risk().sellTaxRateFor(l.type);
        ExitRules.Decision d = ExitRules.decide(p, price, () -> tax, time, c.exit());
        switch (d.action()) {
            case CLOSE_ALL -> {
                BigDecimal level = d.reason() == StockCloseReason.STOP_LOSS ? p.getStopLossPrice() : p.getTrailingStopPrice();
                // 수준을 위에서 뚫고 내려온 틱이면 수준 가격, 처음부터 아래(갭)면 그 틱 가격
                BigDecimal base = prev != null && level != null && prev.compareTo(level) > 0 ? level.max(price) : price;
                sell(l, p.getRemainingQuantity(), base, d.reason(), time, c, cash);
                if (d.reason() == StockCloseReason.STOP_LOSS) {
                    stopsToday[0]++;
                }
                l.stock.markExited();
                trades.add(toTrade(l, date, time));
                return;
            }
            case PARTIAL -> {
                sell(l, d.quantity(), price, d.reason(), time, c, cash);
                if (!p.hasRemainingQuantity()) {
                    l.stock.markExited();
                    trades.add(toTrade(l, date, time));
                    return;
                }
            }
            case HOLD -> { }
        }
        p.updateTrailingStop(price, c.trailingStopPercent(),
            ExitRules.breakEvenPrice(p.getEntryPrice(), c.effectiveExitCostRate()));
        p.updateDayHighPrice(l.dayHigh);
    }

    private static void sell(Live l, int qty, BigDecimal base, StockCloseReason reason, LocalTime time,
                             StockReplayConfig c, BigDecimal[] cash) {
        BigDecimal fill = KrxTickSize.roundDown(base.multiply(BigDecimal.ONE.subtract(c.paperSlippageRate())), l.type);
        BigDecimal tax = c.risk().sellTaxRateFor(l.type);
        l.position.executePartialExit(qty, fill, reason, c.commissionRate(), tax);
        l.exits.add(new ExitFill(time, fill, qty, reason));
        cash[0] = cash[0].add(fill.multiply(BigDecimal.valueOf(qty))
            .multiply(BigDecimal.ONE.subtract(c.commissionRate()).subtract(tax)));
    }

    private static ReplayTrade toTrade(Live l, LocalDate date, LocalTime exitTime) {
        StockPosition p = l.position;
        StockCloseReason reason = p.getCloseReason() != null ? p.getCloseReason()
            : l.exits.get(l.exits.size() - 1).reason();
        return new ReplayTrade(date, l.code, l.entryTime, p.getEntryPrice(), p.getEntryQuantity(), exitTime, reason,
            p.getRealizedPnl(), p.getRealizedPnlPercent(), p.maxFavorableExcursionPct(), p.maxAdverseExcursionPct(),
            List.copyOf(l.exits));
    }

    static boolean isCandidate(UniverseDayEntry e, StockReplayConfig c) {
        if (c.selectedOnly()) {
            return e.selected();
        }
        BigDecimal g = e.gapPercent();
        return g != null && g.compareTo(c.minGapPercent()) >= 0
            && (c.maxGapPercent() == null || g.compareTo(c.maxGapPercent()) <= 0);
    }

    /** 분봉 안의 k번째 틱: 양봉 O→L→H→C, 음봉 O→H→L→C. */
    static int tick(MinuteBar b, int k) {
        boolean bullish = b.close() >= b.open();
        return switch (k) {
            case 0 -> b.open();
            case 1 -> bullish ? b.low() : b.high();
            case 2 -> bullish ? b.high() : b.low();
            default -> b.close();
        };
    }

    private static MinuteBar firstBar(MinuteBar[] bars) {
        for (MinuteBar b : bars) {
            if (b != null) {
                return b;
            }
        }
        return null;
    }

    private static MinuteBar lastBarAtOrBefore(MinuteBar[] bars, int idx) {
        for (int i = Math.min(idx, bars.length - 1); i >= 0; i--) {
            if (bars[i] != null) {
                return bars[i];
            }
        }
        return null;
    }

    private static BigDecimal previousClose(MinuteBar[] bars, int m) {
        MinuteBar prev = m > 0 ? lastBarAtOrBefore(bars, m - 1) : null;
        return prev != null ? BigDecimal.valueOf(prev.close()) : null;
    }

    private static BigDecimal max(BigDecimal a, BigDecimal b) {
        return a == null ? b : a.max(b);
    }
}
