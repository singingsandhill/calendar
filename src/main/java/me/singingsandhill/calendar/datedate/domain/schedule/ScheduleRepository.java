package me.singingsandhill.calendar.datedate.domain.schedule;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ScheduleRepository {

    Optional<Schedule> findById(Long id);

    Optional<Schedule> findByOwnerIdAndYearMonth(String ownerId, int year, int month);

    List<Schedule> findAllByOwnerId(String ownerId);

    Schedule save(Schedule schedule);

    /** 목록·집계·링크에서 사라지게 하되 보관 기간 동안 되돌릴 수 있게 남긴다 (ADR datedate/domain/0018). */
    void markDeleted(Schedule schedule, LocalDateTime deletedAt);

    /** 이 시각 이후에 삭제된 일정 — 최근 삭제 순. */
    List<DeletedSchedule> findDeletedByOwnerId(String ownerId, LocalDateTime deletedSince);

    void restore(DeletedSchedule deletedSchedule);

    /** 이 시각보다 먼저 삭제된 일정을 참여자·투표까지 영구 삭제하고 건수를 낸다. */
    int purgeDeletedBefore(LocalDateTime cutoff);

    boolean existsByOwnerIdAndYearMonth(String ownerId, int year, int month);

    long count();

    /** 모임 데이터 리포트용 — 전체 일정의 생성 시각. */
    List<LocalDateTime> findAllCreatedAt();
}
