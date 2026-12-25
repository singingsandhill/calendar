package me.singingsandhill.calendar.stock.application.bar;

/**
 * 호출 간 최소 간격을 지키는 단순 페이서 — 수집기 전용 (ADR stock/observability/0005).
 * 수집은 장 마감 후 한 스레드에서 순차로 돌기 때문에 토큰 버킷까지는 필요 없다.
 */
public class ApiPacer {

    private final long minIntervalNanos;
    private long lastCallNanos = Long.MIN_VALUE;

    public ApiPacer(long minIntervalMs) {
        this.minIntervalNanos = Math.max(0, minIntervalMs) * 1_000_000L;
    }

    public synchronized void pace() {
        if (minIntervalNanos > 0 && lastCallNanos != Long.MIN_VALUE) {
            long waitNanos = lastCallNanos + minIntervalNanos - System.nanoTime();
            if (waitNanos > 0) {
                try {
                    Thread.sleep(waitNanos / 1_000_000L, (int) (waitNanos % 1_000_000L));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        lastCallNanos = System.nanoTime();
    }
}
