package me.singingsandhill.calendar.stock.domain.bar;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 1분봉 한 개 (ADR stock/observability/0005).
 *
 * 국내 주식·ETF 호가는 원 단위 정수라 가격을 int 로 둔다. 시각은 거래일 + 09:00 기준 분 번호
 * ({@link MinuteBarWindow#indexOf(LocalTime)}) — 키를 짧게 하고 하루치 조회를 기본키 앞부분 범위 검색 한 번으로 끝낸다.
 */
public record MinuteBar(
    LocalDate tradeDate,
    String stockCode,
    int minuteIdx,
    int open,
    int high,
    int low,
    int close,
    long volume
) {
    public MinuteBar {
        if (tradeDate == null || stockCode == null || stockCode.isBlank()) {
            throw new IllegalArgumentException("tradeDate/stockCode required");
        }
        if (minuteIdx < 0 || minuteIdx >= MinuteBarWindow.SIZE) {
            throw new IllegalArgumentException("minuteIdx out of window: " + minuteIdx);
        }
    }

    public LocalTime time() {
        return MinuteBarWindow.timeOf(minuteIdx);
    }
}
