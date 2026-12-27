package me.singingsandhill.calendar.stock.domain.position;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalTime;
import java.util.function.Supplier;

/**
 * 보유 포지션의 청산 판정 — 운영 리스크 루프와 리플레이가 같이 쓰는 순수 함수 (ADR stock/observability/0005).
 *
 * 순서: 손절 → 트레일링 → 익절(TP3 &gt; TP2 &gt; TP1, 비용·시간감쇠 게이트). 가격 경로 기록, 트레일링 갱신, 당일고가 갱신,
 * 주문·저장은 호출측 몫이다. 판정 규칙 자체는 {@link StockPosition} 의 should* 메서드에 있다.
 */
public final class ExitRules {

    private ExitRules() {}

    /**
     * @param tp1Percent / tp3Percent 진입가 대비 %
     * @param tp1Ratio / tp2Ratio     부분청산 비율
     * @param commissionRate          매수·매도 각각
     * @param slippageBuffer          비율(0.002 = 0.2%)
     * @param minProfitThreshold      시간감쇠 시작 최소 순익(비율)
     * @param minProfitThresholdLate  감쇠 목표(비율)
     * @param decayStart / decayEnd   감쇠 구간 — 트레이딩 루프 시작 ~ 최종 청산
     */
    public record Params(
        BigDecimal tp1Percent,
        BigDecimal tp3Percent,
        BigDecimal tp1Ratio,
        BigDecimal tp2Ratio,
        BigDecimal commissionRate,
        BigDecimal slippageBuffer,
        boolean timeDecayEnabled,
        BigDecimal minProfitThreshold,
        BigDecimal minProfitThresholdLate,
        LocalTime decayStart,
        LocalTime decayEnd
    ) {}

    public enum Action { HOLD, CLOSE_ALL, PARTIAL }

    public record Decision(Action action, StockCloseReason reason, int quantity) {
        static final Decision HOLD = new Decision(Action.HOLD, null, 0);
    }

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /**
     * @param sellTaxRate 익절 게이트에서만 필요해 지연 조회한다(운영에서는 종목 유형 DB 조회).
     */
    public static Decision decide(StockPosition position, BigDecimal price, Supplier<BigDecimal> sellTaxRate,
                                  LocalTime now, Params p) {
        if (position.shouldStopLoss(price)) {
            return new Decision(Action.CLOSE_ALL, StockCloseReason.STOP_LOSS, position.getRemainingQuantity());
        }
        if (position.shouldTrailingStop(price)) {
            return new Decision(Action.CLOSE_ALL, StockCloseReason.TRAILING_STOP, position.getRemainingQuantity());
        }

        boolean tp3 = position.shouldTp3(price, p.tp3Percent());
        boolean tp2 = !tp3 && position.shouldTp2(price);
        boolean tp1 = !tp3 && !tp2 && position.shouldTp1(price, p.tp1Percent());
        if (!tp1 && !tp2 && !tp3) {
            return Decision.HOLD;
        }

        BigDecimal minProfitPct = timeDecayThreshold(now, p).multiply(HUNDRED);
        // 시장가 슬리피지를 순익에서 차감한다 — 명목상 익절이 실제로는 순손실이 될 수 있다 (2026-07-24 리뷰 §4)
        BigDecimal pnlPctWithFee = position.calculateUnrealizedPnlPctWithFee(price, p.commissionRate(), sellTaxRate.get())
            .subtract(p.slippageBuffer().multiply(HUNDRED));

        // 강한 트리거(TP3 > TP2 > TP1)부터 독립적으로. 가장 강한 매칭 하나만 시도하고, 게이트 미달이면 보류.
        if (tp3) {
            return gate(pnlPctWithFee, minProfitPct, position.calculateTp3Quantity(), StockCloseReason.TP3);
        }
        if (tp2) {
            return gate(pnlPctWithFee, minProfitPct, position.calculateTp2Quantity(p.tp2Ratio()), StockCloseReason.TP2);
        }
        return gate(pnlPctWithFee, minProfitPct, position.calculateTp1Quantity(p.tp1Ratio()), StockCloseReason.TP1);
    }

    private static Decision gate(BigDecimal pnlPctWithFee, BigDecimal minProfitPct, int quantity,
                                 StockCloseReason reason) {
        if (pnlPctWithFee.compareTo(minProfitPct) < 0 || quantity <= 0) {
            return Decision.HOLD;
        }
        return new Decision(Action.PARTIAL, reason, quantity);
    }

    /**
     * 시간 기반 최소 수익률(비율). decayStart 전에는 minProfitThreshold, decayEnd 이후 0, 그 사이 minProfitThresholdLate 를
     * 향해 선형 감소 (ADR stock/algorithm/0001·0009).
     */
    public static BigDecimal timeDecayThreshold(LocalTime now, Params p) {
        if (!p.timeDecayEnabled()) {
            return p.minProfitThreshold();
        }
        if (now.isBefore(p.decayStart())) {
            return p.minProfitThreshold();
        }
        if (!now.isBefore(p.decayEnd())) {
            return BigDecimal.ZERO;
        }
        long total = Duration.between(p.decayStart(), p.decayEnd()).getSeconds();
        long elapsed = Duration.between(p.decayStart(), now).getSeconds();
        BigDecimal progress = BigDecimal.valueOf(elapsed).divide(BigDecimal.valueOf(total), 6, RoundingMode.HALF_UP);
        return p.minProfitThreshold().subtract(
            p.minProfitThreshold().subtract(p.minProfitThresholdLate()).multiply(progress));
    }

    /** 손익분기점 = 진입가 × (1 + 왕복비용), 원 단위 올림 — 트레일링 하한. */
    public static BigDecimal breakEvenPrice(BigDecimal entryPrice, BigDecimal roundTripCostRate) {
        return entryPrice.multiply(BigDecimal.ONE.add(roundTripCostRate)).setScale(0, RoundingMode.UP);
    }
}
