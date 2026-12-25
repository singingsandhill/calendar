package me.singingsandhill.calendar.stock.domain.stock;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 갭 눌림 상태 전이 — 운영 루프와 리플레이가 같이 쓰는 순수 함수 (ADR stock/observability/0005).
 *
 * WATCHING → HIGH_FORMED → PULLBACK → (반등 확인) 까지만 다룬다. 반등 확인 뒤 진입 조건 검증
 * ({@link EntryGate})과 ENTRY_READY 전환, 시그널·로그 저장은 호출측 몫이다. I/O 가 없고 시각은 인자로 받는다.
 */
public final class PullbackStateMachine {

    private PullbackStateMachine() {}

    /** 전이 임계값 — {@code stock.entry.*} 에서 만든다. 단위는 %. */
    public record Thresholds(
        BigDecimal highThresholdPercent,
        BigDecimal pullbackMinPercent,
        BigDecimal pullbackMaxPercent,
        BigDecimal bounceThresholdPercent
    ) {}

    public enum Transition {
        NONE,
        /** WATCHING → HIGH_FORMED */
        HIGH_FORMED,
        /** HIGH_FORMED → PULLBACK */
        PULLBACK_STARTED,
        /** PULLBACK 중 신고가 → HIGH_FORMED (ADR stock/algorithm/0012) */
        HIGH_RESET,
        /** 고점 대비 과도한 하락 → FILTERED_OUT */
        FILTERED_OUT,
        /** PULLBACK 에서 저점 대비 반등 확인 — 상태는 그대로, 호출측이 진입 조건을 검증한다 */
        BOUNCE_CONFIRMED
    }

    /**
     * 한 시세 틱(또는 분봉 하나)을 반영한다. 호출 전에 {@code stock.updateCurrentPrice(price)} 가 되어 있어야 한다.
     *
     * @param highCandidate 기준 고점 후보 = max(현재가, 거래소 당일고가) (ADR stock/algorithm/0012)
     * @param now           고점 형성·눌림 시작 시각으로 기록할 시각
     */
    public static Transition step(Stock stock, BigDecimal price, BigDecimal highCandidate,
                                  Thresholds t, LocalDateTime now) {
        switch (stock.getState()) {
            case WATCHING -> {
                if (stock.isHighFormed(t.highThresholdPercent())) {
                    stock.recordHighFormed(highCandidate, now);
                    return Transition.HIGH_FORMED;
                }
                return Transition.NONE;
            }
            case HIGH_FORMED -> {
                // 고점은 HIGH_FORMED 동안 장중 최고가를 따라간다
                stock.raiseHighAfterOpen(highCandidate);
                if (stock.isPullbackTooDeep(t.pullbackMaxPercent())) {
                    stock.markFilteredOut();
                    return Transition.FILTERED_OUT;
                }
                if (stock.isInPullbackRange(t.pullbackMinPercent(), t.pullbackMaxPercent())) {
                    stock.recordPullbackStart(price, now);
                    return Transition.PULLBACK_STARTED;
                }
                return Transition.NONE;
            }
            case PULLBACK -> {
                BigDecimal high = stock.getHighAfterOpen();
                if (high != null && highCandidate.compareTo(high) > 0) {
                    stock.resetToHighFormed(highCandidate);
                    return Transition.HIGH_RESET;
                }
                if (stock.isPullbackTooDeep(t.pullbackMaxPercent())) {
                    stock.markFilteredOut();
                    return Transition.FILTERED_OUT;
                }
                stock.updatePullbackLow(price);
                return stock.isBounceConfirmed(t.bounceThresholdPercent())
                    ? Transition.BOUNCE_CONFIRMED
                    : Transition.NONE;
            }
            default -> {
                return Transition.NONE;
            }
        }
    }

    /** 기준 고점 후보 = max(현재가, 거래소 당일고가). 당일고가가 없거나 0 이면 현재가. */
    public static BigDecimal highCandidate(BigDecimal currentPrice, BigDecimal dayHigh) {
        if (dayHigh == null || dayHigh.compareTo(BigDecimal.ZERO) <= 0) {
            return currentPrice;
        }
        return dayHigh.max(currentPrice);
    }
}
