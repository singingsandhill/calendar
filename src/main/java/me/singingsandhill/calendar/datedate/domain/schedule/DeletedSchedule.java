package me.singingsandhill.calendar.datedate.domain.schedule;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 삭제했지만 아직 되돌릴 수 있는 일정 (ADR datedate/domain/0018).
 * 보관 기간이 지나면 참여자·투표까지 영구 삭제된다.
 */
public record DeletedSchedule(
        Long id,
        String ownerId,
        int year,
        int month,
        int participantCount,
        LocalDateTime deletedAt
) {

    public static final int RETENTION_DAYS = 30;

    /** 이 시각보다 먼저 삭제된 일정은 되돌릴 수 없고 정리 대상이다. 화면에 날짜로 안내하므로 그날 끝까지 되돌릴 수 있게 한다. */
    public static LocalDateTime retentionCutoff(LocalDateTime now) {
        return now.toLocalDate().minusDays(RETENTION_DAYS).atStartOfDay();
    }

    public LocalDate restorableUntil() {
        return deletedAt.plusDays(RETENTION_DAYS).toLocalDate();
    }
}
