package me.singingsandhill.calendar.stock.domain.bar;

/**
 * 종목·날짜 단위 분봉 수집 상태 (수집 장부, ADR stock/observability/0005).
 */
public enum BarFetchStatus {
    /** 두 호출 모두 성공. 다시 받지 않는다. */
    COMPLETE,
    /** 첫 호출만 성공(09:00~09:30 구간 누락). 다음 실행에서 다시 받는다. */
    PARTIAL,
    /** API 오류. maxAttempts 까지 다음 실행에서 재시도. */
    FAILED,
    /** 빈 응답(휴장·거래정지·보관 기간 초과). 다시 받지 않는다. */
    NO_DATA;

    /** 장부에 이 상태가 있으면 API 를 부르지 않는다. */
    public boolean isFinal() {
        return this == COMPLETE || this == NO_DATA;
    }
}
