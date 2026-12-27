package me.singingsandhill.calendar.datedate.infrastructure.persistence.adapter;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.stereotype.Repository;

import me.singingsandhill.calendar.datedate.domain.participant.Participant;
import me.singingsandhill.calendar.datedate.domain.participant.ParticipantColor;
import me.singingsandhill.calendar.datedate.domain.participant.ParticipantAvailability;
import me.singingsandhill.calendar.datedate.domain.participant.ParticipantRepository;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.entity.ParticipantJpaEntity;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.entity.ScheduleJpaEntity;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.repository.ParticipantJpaRepository;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.repository.ScheduleJpaRepository;

@Repository
public class ParticipantRepositoryAdapter implements ParticipantRepository {

    private final ParticipantJpaRepository participantJpaRepository;
    private final ScheduleJpaRepository scheduleJpaRepository;

    public ParticipantRepositoryAdapter(ParticipantJpaRepository participantJpaRepository,
                                         ScheduleJpaRepository scheduleJpaRepository) {
        this.participantJpaRepository = participantJpaRepository;
        this.scheduleJpaRepository = scheduleJpaRepository;
    }

    @Override
    public Optional<Participant> findById(Long id) {
        return participantJpaRepository.findById(id)
                .filter(entity -> !entity.getSchedule().isDeleted())
                .map(this::toDomain);
    }

    @Override
    public List<Participant> findAllByScheduleId(Long scheduleId) {
        return participantJpaRepository.findAllByScheduleId(scheduleId).stream()
                .map(this::toDomain)
                .collect(Collectors.toList());
    }

    @Override
    public Participant save(Participant participant) {
        ParticipantJpaEntity entity;

        if (participant.getId() != null) {
            entity = participantJpaRepository.findById(participant.getId())
                    .orElseThrow(() -> new IllegalStateException("Participant not found: " + participant.getId()));
            entity.setName(participant.getName());
            entity.setSelections(participant.getSelections());
            entity.setUpdatedAt(participant.getUpdatedAt());
        } else {
            ScheduleJpaEntity schedule = scheduleJpaRepository.findById(participant.getScheduleId())
                    .orElseThrow(() -> new IllegalStateException("Schedule not found: " + participant.getScheduleId()));

            entity = new ParticipantJpaEntity(
                    schedule,
                    participant.getName(),
                    participant.getColorHex(),
                    participant.getSelections(),
                    participant.getUpdatedAt()
            );
        }

        ParticipantJpaEntity saved = participantJpaRepository.save(entity);
        Participant result = toDomain(saved);
        result.setId(saved.getId());
        return result;
    }

    @Override
    public void delete(Participant participant) {
        participantJpaRepository.deleteById(participant.getId());
    }

    @Override
    public int countByScheduleId(Long scheduleId) {
        return participantJpaRepository.countByScheduleId(scheduleId);
    }

    @Override
    public boolean existsByScheduleIdAndName(Long scheduleId, String name) {
        return participantJpaRepository.existsByScheduleIdAndName(scheduleId, name);
    }

    @Override
    public long count() {
        return participantJpaRepository.countByScheduleDeletedAtIsNull();
    }

    @Override
    public List<ParticipantAvailability> findAllAvailability() {
        return participantJpaRepository.findAllWithSchedule().stream()
                .map(p -> new ParticipantAvailability(
                        p.getSchedule().getId(),
                        p.getSchedule().getYear(),
                        p.getSchedule().getMonth(),
                        p.getSchedule().getWeeks(),
                        p.getSchedule().getCreatedAt(),
                        p.getSelections()))
                .toList();
    }

    private Participant toDomain(ParticipantJpaEntity entity) {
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
