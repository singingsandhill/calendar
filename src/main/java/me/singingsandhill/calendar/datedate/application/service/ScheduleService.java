package me.singingsandhill.calendar.datedate.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import me.singingsandhill.calendar.datedate.application.exception.DuplicateScheduleException;
import me.singingsandhill.calendar.datedate.application.exception.ScheduleNotFoundException;
import me.singingsandhill.calendar.datedate.application.exception.ScheduleRestoreConflictException;
import me.singingsandhill.calendar.datedate.domain.schedule.DeletedSchedule;
import me.singingsandhill.calendar.datedate.domain.schedule.Schedule;
import me.singingsandhill.calendar.datedate.domain.schedule.ScheduleRepository;

@Service
@Transactional(readOnly = true)
public class ScheduleService {

    private final ScheduleRepository scheduleRepository;
    private final OwnerService ownerService;
    private final Clock clock;

    public ScheduleService(ScheduleRepository scheduleRepository, OwnerService ownerService, Clock clock) {
        this.scheduleRepository = scheduleRepository;
        this.ownerService = ownerService;
        this.clock = clock;
    }

    public Schedule getSchedule(Long scheduleId) {
        return scheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    public Schedule getScheduleByOwnerAndYearMonth(String ownerId, int year, int month) {
        return findScheduleByOwnerAndYearMonth(ownerId, year, month)
                .orElseThrow(() -> new ScheduleNotFoundException(ownerId, year, month));
    }

    public Optional<Schedule> findScheduleByOwnerAndYearMonth(String ownerId, int year, int month) {
        return scheduleRepository.findByOwnerIdAndYearMonth(ownerId, year, month);
    }

    public List<Schedule> getSchedulesByOwnerId(String ownerId) {
        return scheduleRepository.findAllByOwnerId(ownerId);
    }

    @Transactional
    public Schedule createSchedule(String ownerId, int year, int month, Integer weeks) {
        ownerService.getOrCreateOwner(ownerId);

        if (scheduleRepository.existsByOwnerIdAndYearMonth(ownerId, year, month)) {
            throw new DuplicateScheduleException(ownerId, year, month);
        }

        Schedule schedule = new Schedule(ownerId, year, month, weeks);
        return scheduleRepository.save(schedule);
    }

    @Transactional
    public void deleteSchedule(String ownerId, int year, int month) {
        Schedule schedule = scheduleRepository.findByOwnerIdAndYearMonth(ownerId, year, month)
                .orElseThrow(() -> new ScheduleNotFoundException(ownerId, year, month));
        scheduleRepository.markDeleted(schedule, LocalDateTime.now(clock));
    }

    /** 보관 기간(30일) 안에 있어 되돌릴 수 있는 일정 — 최근 삭제 순 (ADR datedate/domain/0018). */
    public List<DeletedSchedule> getRestorableSchedules(String ownerId) {
        return scheduleRepository.findDeletedByOwnerId(ownerId,
                DeletedSchedule.retentionCutoff(LocalDateTime.now(clock)));
    }

    @Transactional
    public DeletedSchedule restoreSchedule(String ownerId, Long scheduleId) {
        DeletedSchedule deleted = getRestorableSchedules(ownerId).stream()
                .filter(schedule -> schedule.id().equals(scheduleId))
                .findFirst()
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        if (scheduleRepository.existsByOwnerIdAndYearMonth(ownerId, deleted.year(), deleted.month())) {
            throw new ScheduleRestoreConflictException(ownerId, deleted.year(), deleted.month());
        }
        scheduleRepository.restore(deleted);
        return deleted;
    }

    @Transactional
    public int purgeExpiredSchedules() {
        return scheduleRepository.purgeDeletedBefore(DeletedSchedule.retentionCutoff(LocalDateTime.now(clock)));
    }

    @Transactional
    public Schedule updateSchedule(String ownerId, int year, int month, Integer weeks, String description) {
        Schedule schedule = scheduleRepository.findByOwnerIdAndYearMonth(ownerId, year, month)
                .orElseThrow(() -> new ScheduleNotFoundException(ownerId, year, month));

        boolean changed = false;
        if (weeks != null) {
            schedule.changeWeeks(weeks);
            changed = true;
        }
        if (description != null) {
            schedule.changeDescription(description);
            changed = true;
        }

        return changed ? scheduleRepository.save(schedule) : schedule;
    }
}
