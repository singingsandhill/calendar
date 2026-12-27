package me.singingsandhill.calendar.datedate.infrastructure.persistence.adapter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.stereotype.Repository;

import me.singingsandhill.calendar.datedate.domain.participant.Participant;
import me.singingsandhill.calendar.datedate.domain.participant.ParticipantColor;
import me.singingsandhill.calendar.datedate.domain.schedule.DeletedSchedule;
import me.singingsandhill.calendar.datedate.domain.schedule.Schedule;
import me.singingsandhill.calendar.datedate.domain.schedule.ScheduleRepository;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.entity.OwnerJpaEntity;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.entity.ParticipantJpaEntity;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.entity.ScheduleJpaEntity;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.repository.OwnerJpaRepository;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.repository.ScheduleJpaRepository;

@Repository
public class ScheduleRepositoryAdapter implements ScheduleRepository {

    private final ScheduleJpaRepository scheduleJpaRepository;
    private final OwnerJpaRepository ownerJpaRepository;

    public ScheduleRepositoryAdapter(ScheduleJpaRepository scheduleJpaRepository,
                                      OwnerJpaRepository ownerJpaRepository) {
        this.scheduleJpaRepository = scheduleJpaRepository;
        this.ownerJpaRepository = ownerJpaRepository;
    }

    @Override
    public Optional<Schedule> findById(Long id) {
        return scheduleJpaRepository.findByIdWithParticipants(id)
                .map(this::toDomain);
    }

    @Override
    public Optional<Schedule> findByOwnerIdAndYearMonth(String ownerId, int year, int month) {
        return scheduleJpaRepository.findByOwnerIdAndYearMonth(ownerId, year, month)
                .map(this::toDomain);
    }

    @Override
    public List<Schedule> findAllByOwnerId(String ownerId) {
        return scheduleJpaRepository.findAllByOwnerId(ownerId).stream()
                .map(this::toDomain)
                .collect(Collectors.toList());
    }

    @Override
    public Schedule save(Schedule schedule) {
        OwnerJpaEntity owner = getOwner(schedule.getOwnerId());

        ScheduleJpaEntity entity;
        if (schedule.getId() != null) {
            entity = getEntity(schedule.getId());
            entity.setWeeks(schedule.getWeeks());
            entity.setDescription(schedule.getDescription());
        } else {
            entity = new ScheduleJpaEntity(
                    owner,
                    schedule.getYear(),
                    schedule.getMonth(),
                    schedule.getWeeks(),
                    schedule.getCreatedAt()
            );
            entity.setDescription(schedule.getDescription());
        }

        ScheduleJpaEntity saved = scheduleJpaRepository.save(entity);
        Schedule result = toDomain(saved);
        result.setId(saved.getId());
        return result;
    }

    @Override
    public void markDeleted(Schedule schedule, LocalDateTime deletedAt) {
        ScheduleJpaEntity entity = getEntity(schedule.getId());
        entity.markDeleted(deletedAt);
        scheduleJpaRepository.save(entity);
    }

    @Override
    public List<DeletedSchedule> findDeletedByOwnerId(String ownerId, LocalDateTime deletedSince) {
        return scheduleJpaRepository
                .findAllByDeletedOwnerIdAndDeletedAtGreaterThanEqualOrderByDeletedAtDesc(ownerId, deletedSince)
                .stream()
                .map(entity -> new DeletedSchedule(
                        entity.getId(),
                        entity.getDeletedOwnerId(),
                        entity.getYear(),
                        entity.getMonth(),
                        entity.getParticipants().size(),
                        entity.getDeletedAt()))
                .toList();
    }

    @Override
    public void restore(DeletedSchedule deletedSchedule) {
        ScheduleJpaEntity entity = getEntity(deletedSchedule.id());
        entity.restore(getOwner(deletedSchedule.ownerId()));
        scheduleJpaRepository.save(entity);
    }

    @Override
    public int purgeDeletedBefore(LocalDateTime cutoff) {
        List<ScheduleJpaEntity> expired = scheduleJpaRepository.findAllByDeletedAtBefore(cutoff);
        scheduleJpaRepository.deleteAll(expired);
        return expired.size();
    }

    @Override
    public boolean existsByOwnerIdAndYearMonth(String ownerId, int year, int month) {
        return scheduleJpaRepository.existsByOwnerIdAndYearMonth(ownerId, year, month);
    }

    @Override
    public long count() {
        return scheduleJpaRepository.countByDeletedAtIsNull();
    }

    @Override
    public List<LocalDateTime> findAllCreatedAt() {
        return scheduleJpaRepository.findAllCreatedAt();
    }

    private OwnerJpaEntity getOwner(String ownerId) {
        return ownerJpaRepository.findById(ownerId)
                .orElseThrow(() -> new IllegalStateException("Owner not found: " + ownerId));
    }

    private ScheduleJpaEntity getEntity(Long id) {
        return scheduleJpaRepository.findById(id)
                .orElseThrow(() -> new IllegalStateException("Schedule not found: " + id));
    }

    private Schedule toDomain(ScheduleJpaEntity entity) {
        return new Schedule(
                entity.getId(),
                entity.getOwnerId(),
                entity.getYear(),
                entity.getMonth(),
                entity.getWeeks(),
                entity.getCreatedAt(),
                entity.getParticipants().stream()
                        .map(this::participantToDomain)
                        .collect(Collectors.toList()),
                entity.getDescription()
        );
    }

    private Participant participantToDomain(ParticipantJpaEntity entity) {
        return new Participant(
                entity.getId(),
                entity.getScheduleId(),
                entity.getName(),
                new ParticipantColor(entity.getColor()),
                entity.getSelections(),
                entity.getUpdatedAt()
        );
    }
}
