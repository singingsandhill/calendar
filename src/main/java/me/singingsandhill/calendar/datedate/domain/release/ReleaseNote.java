package me.singingsandhill.calendar.datedate.domain.release;

import java.time.LocalDate;

/**
 * /updates 업데이트 소식 1건.
 *
 * <p>문구는 메시지 키 {@code updates.note.<key>.title}, {@code updates.note.<key>.item1..itemCount} 에 둔다.
 * {@code date} 는 변경이 저장소에 반영된 날(커밋 날짜)이다 — 화면·sitemap lastmod 가 이 값을 쓴다.
 */
public record ReleaseNote(String key, LocalDate date, int itemCount) {

    public ReleaseNote {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("key must not be blank");
        }
        if (date == null) {
            throw new IllegalArgumentException("date must not be null");
        }
        if (itemCount < 1) {
            throw new IllegalArgumentException("itemCount must be >= 1");
        }
    }
}
