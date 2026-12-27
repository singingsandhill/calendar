package me.singingsandhill.calendar.stock.domain.stock;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 반등 확인 뒤 진입 조건 판정 — 체결강도·호가 불균형·눌림 지속시간 (ADR stock/algorithm/0003·0013,
 * 순수 함수 분리는 stock/observability/0005).
 *
 * 체결강도·호가 통과 여부는 시세 I/O 가 필요해 호출측이 계산해 넘긴다. 리플레이처럼 그 값을 알 수 없으면
 * 호출측이 가정(통과/실패)을 정해 넘긴다.
 */
public final class EntryGate {

    private EntryGate() {}

    /**
     * @param soft             true 면 3개 중 2개, false 면 3개 모두
     * @param durationRequired 눌림 지속시간 필수 (ADR stock/algorithm/0013)
     */
    public record Params(boolean soft, boolean durationRequired, int minPullbackMinutes, int maxPullbackMinutes) {}

    public record Decision(
        boolean accepted,
        int passed,
        int required,
        boolean strengthPassed,
        boolean imbalancePassed,
        boolean timePassed,
        String rejectReason
    ) {}

    public static final int TOTAL_CONDITIONS = 3;

    /** 눌림 시작부터 now 까지가 [min, max] 분 안인지. 시작 시각이 없으면 실패(데이터 부족 ≠ 통과). */
    public static boolean timePassed(LocalDateTime pullbackStartAt, LocalDateTime now, Params p) {
        if (pullbackStartAt == null) {
            return false;
        }
        long minutes = Duration.between(pullbackStartAt, now).toMinutes();
        return minutes >= p.minPullbackMinutes() && minutes <= p.maxPullbackMinutes();
    }

    public static Decision evaluate(boolean strengthPassed, boolean imbalancePassed,
                                    LocalDateTime pullbackStartAt, LocalDateTime now, Params p) {
        boolean time = timePassed(pullbackStartAt, now, p);
        int passed = (strengthPassed ? 1 : 0) + (imbalancePassed ? 1 : 0) + (time ? 1 : 0);
        int required = p.soft() ? 2 : TOTAL_CONDITIONS;
        boolean accepted = passed >= required && (!p.durationRequired() || time);
        String reason = accepted ? null
            : (p.durationRequired() && !time ? "time" : firstReason(strengthPassed, imbalancePassed, time));
        return new Decision(accepted, passed, required, strengthPassed, imbalancePassed, time, reason);
    }

    private static String firstReason(boolean strength, boolean imbalance, boolean time) {
        if (!strength) return "strength";
        if (!imbalance) return "imbalance";
        if (!time) return "time";
        return "unknown";
    }
}
