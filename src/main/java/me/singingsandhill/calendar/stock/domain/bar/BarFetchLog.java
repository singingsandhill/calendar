package me.singingsandhill.calendar.stock.domain.bar;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 수집 장부 한 줄 — 종목·날짜마다 하나.
 */
public record BarFetchLog(
    LocalDate tradeDate,
    String stockCode,
    BarFetchStatus status,
    int barCount,
    int attempts,
    LocalDateTime fetchedAt
) {
    /** 더 받을 필요가 없는지 (완료·빈 응답이거나 시도 한도 소진). */
    public boolean isSettled(int maxAttempts) {
        return status.isFinal() || attempts >= maxAttempts;
    }
}
