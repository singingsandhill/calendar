package me.singingsandhill.calendar.datedate.application.service;

import java.util.List;
import java.util.function.Consumer;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import me.singingsandhill.calendar.datedate.application.exception.InvalidSelectionException;
import me.singingsandhill.calendar.datedate.application.exception.ParticipantNotFoundException;
import me.singingsandhill.calendar.datedate.application.exception.ScheduleNotFoundException;
import me.singingsandhill.calendar.datedate.domain.location.Location;
import me.singingsandhill.calendar.datedate.domain.location.LocationRepository;
import me.singingsandhill.calendar.datedate.domain.menu.Menu;
import me.singingsandhill.calendar.datedate.domain.menu.MenuRepository;
import me.singingsandhill.calendar.datedate.domain.participant.Participant;
import me.singingsandhill.calendar.datedate.domain.participant.ParticipantRepository;
import me.singingsandhill.calendar.datedate.domain.schedule.Schedule;
import me.singingsandhill.calendar.datedate.domain.schedule.ScheduleRepository;
import me.singingsandhill.calendar.datedate.domain.timeslot.TimeSlot;
import me.singingsandhill.calendar.datedate.domain.timeslot.TimeSlotRepository;

@Service
@Transactional(readOnly = true)
public class ParticipantService {

    private final ParticipantRepository participantRepository;
    private final ScheduleRepository scheduleRepository;
    private final LocationRepository locationRepository;
    private final MenuRepository menuRepository;
    private final TimeSlotRepository timeSlotRepository;

    public ParticipantService(ParticipantRepository participantRepository,
                               ScheduleRepository scheduleRepository,
                               LocationRepository locationRepository,
                               MenuRepository menuRepository,
                               TimeSlotRepository timeSlotRepository) {
        this.participantRepository = participantRepository;
        this.scheduleRepository = scheduleRepository;
        this.locationRepository = locationRepository;
        this.menuRepository = menuRepository;
        this.timeSlotRepository = timeSlotRepository;
    }

    public Participant getParticipant(Long participantId) {
        return participantRepository.findById(participantId)
                .orElseThrow(() -> new ParticipantNotFoundException(participantId));
    }

    public List<Participant> getParticipantsByScheduleId(Long scheduleId) {
        return participantRepository.findAllByScheduleId(scheduleId);
    }

    @Transactional
    public Participant addParticipant(Long scheduleId, String name) {
        Schedule schedule = scheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));

        Participant participant = new Participant(scheduleId, name, schedule.nextColorIndex());
        schedule.addParticipant(participant);
        return participantRepository.save(participant);
    }

    @Transactional
    public void deleteParticipant(Long participantId) {
        Participant participant = participantRepository.findById(participantId)
                .orElseThrow(() -> new ParticipantNotFoundException(participantId));
        updateVotes(participant.getScheduleId(), participant.getName(),
                location -> location.removeVote(participant.getName()),
                menu -> menu.removeVote(participant.getName()),
                timeSlot -> timeSlot.removeVote(participant.getName()));
        participantRepository.delete(participant);
    }

    @Transactional
    public Participant renameParticipant(Long participantId, String newName) {
        Participant participant = participantRepository.findById(participantId)
                .orElseThrow(() -> new ParticipantNotFoundException(participantId));
        Schedule schedule = scheduleRepository.findById(participant.getScheduleId())
                .orElseThrow(() -> new ScheduleNotFoundException(participant.getScheduleId()));

        String oldName = participant.getName();
        if (oldName.equals(newName)) {
            return participant;
        }
        schedule.validateParticipantRename(participantId, newName);
        participant.rename(newName);
        updateVotes(participant.getScheduleId(), oldName,
                location -> location.renameVoter(oldName, newName),
                menu -> menu.renameVoter(oldName, newName),
                timeSlot -> timeSlot.renameVoter(oldName, newName));
        return participantRepository.save(participant);
    }

    // 투표는 참여자 ID 가 아니라 이름으로 저장된다 — 그 이름의 표가 있는 항목만 바꿔 저장한다 (ADR datedate/domain/0017)
    private void updateVotes(Long scheduleId, String voterName, Consumer<Location> onLocation,
                             Consumer<Menu> onMenu, Consumer<TimeSlot> onTimeSlot) {
        locationRepository.findAllByScheduleId(scheduleId).stream()
                .filter(location -> location.hasVoter(voterName))
                .forEach(location -> {
                    onLocation.accept(location);
                    locationRepository.save(location);
                });
        menuRepository.findAllByScheduleId(scheduleId).stream()
                .filter(menu -> menu.hasVoter(voterName))
                .forEach(menu -> {
                    onMenu.accept(menu);
                    menuRepository.save(menu);
                });
        timeSlotRepository.findAllByScheduleId(scheduleId).stream()
                .filter(timeSlot -> timeSlot.hasVoter(voterName))
                .forEach(timeSlot -> {
                    onTimeSlot.accept(timeSlot);
                    timeSlotRepository.save(timeSlot);
                });
    }

    @Transactional
    public Participant updateSelections(Long participantId, List<Integer> selections) {
        Participant participant = participantRepository.findById(participantId)
                .orElseThrow(() -> new ParticipantNotFoundException(participantId));

        Schedule schedule = scheduleRepository.findById(participant.getScheduleId())
                .orElseThrow(() -> new ScheduleNotFoundException(participant.getScheduleId()));

        int totalDays = schedule.getTotalDays();
        List<Integer> safeSelections = selections != null ? selections : List.of();

        try {
            participant.updateSelections(safeSelections, totalDays);
        } catch (IllegalArgumentException e) {
            throw new InvalidSelectionException(extractInvalidDay(safeSelections, totalDays), totalDays);
        }
        return participantRepository.save(participant);
    }

    private int extractInvalidDay(List<Integer> selections, int totalDays) {
        return selections.stream()
                .filter(d -> d < 1 || d > totalDays)
                .findFirst()
                .orElse(-1);
    }
}
