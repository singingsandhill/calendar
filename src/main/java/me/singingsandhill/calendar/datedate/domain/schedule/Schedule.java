package me.singingsandhill.calendar.datedate.domain.schedule;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import me.singingsandhill.calendar.datedate.application.exception.DuplicateParticipantException;
import me.singingsandhill.calendar.datedate.application.exception.ParticipantLimitExceededException;
import me.singingsandhill.calendar.datedate.domain.participant.Participant;
import me.singingsandhill.calendar.datedate.domain.participant.ParticipantColor;

public class Schedule {

    public static final int MAX_PARTICIPANTS = 10;
    public static final int MAX_DESCRIPTION_LENGTH = 500;
    private static final int EXTENDED_WEEKS = 7;

    private Long id;
    private final String ownerId;
    private final YearMonth yearMonth;
    private int weeks;
    private final LocalDateTime createdAt;
    private final List<Participant> participants;
    private String description;

    public Schedule(String ownerId, int year, int month) {
        this(null, ownerId, year, month, EXTENDED_WEEKS, LocalDateTime.now(), new ArrayList<>(), null);
    }

    public Schedule(String ownerId, int year, int month, Integer weeks) {
        this(null, ownerId, year, month, weeks != null ? weeks : EXTENDED_WEEKS, LocalDateTime.now(), new ArrayList<>(), null);
    }

    public Schedule(Long id, String ownerId, int year, int month, Integer weeks,
                    LocalDateTime createdAt, List<Participant> participants, String description) {
        this.id = id;
        this.ownerId = ownerId;
        this.yearMonth = YearMonth.of(year, month);
        this.weeks = weeks != null ? weeks : EXTENDED_WEEKS;
        this.createdAt = createdAt;
        this.participants = new ArrayList<>(participants);
        this.description = description;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public int getYear() {
        return yearMonth.year();
    }

    public int getMonth() {
        return yearMonth.month();
    }

    public YearMonth getYearMonth() {
        return yearMonth;
    }

    public int getWeeks() {
        return weeks;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public List<Participant> getParticipants() {
        return Collections.unmodifiableList(participants);
    }

    public String getDescription() {
        return description;
    }

    public int getParticipantCount() {
        return participants.size();
    }

    public int getDaysInMonth() {
        return yearMonth.getDaysInMonth();
    }

    public int getFirstDayOfWeek() {
        return yearMonth.getFirstDayOfWeek();
    }

    /**
     * 총 표시 일수를 반환합니다.
     * 7주 확장 모드면 49일, 기존 모드면 daysInMonth를 반환합니다.
     */
    public int getTotalDays() {
        if (isExtendedMode()) {
            return YearMonth.FIXED_TOTAL_DAYS;
        }
        return getDaysInMonth();
    }

    /**
     * 7주 확장 모드인지 확인합니다.
     */
    public boolean isExtendedMode() {
        return weeks == EXTENDED_WEEKS;
    }

    public boolean canAddParticipant() {
        return participants.size() < MAX_PARTICIPANTS;
    }

    public void addParticipant(Participant participant) {
        if (!canAddParticipant()) {
            throw new ParticipantLimitExceededException();
        }
        if (hasParticipantWithName(participant.getName())) {
            throw new DuplicateParticipantException(participant.getName());
        }
        participants.add(participant);
    }

    public boolean hasParticipantWithName(String name) {
        return participants.stream()
                .anyMatch(p -> p.getName().equalsIgnoreCase(name));
    }

    /** 이름을 바꿀 수 있는지 — 자기 자신은 빼고 비교하므로 대소문자만 바꾸는 것은 허용한다. */
    public void validateParticipantRename(Long participantId, String newName) {
        boolean taken = participants.stream()
                .anyMatch(p -> !p.getId().equals(participantId) && p.getName().equalsIgnoreCase(newName));
        if (taken) {
            throw new DuplicateParticipantException(newName);
        }
    }

    /**
     * 참여자 중 한 명이라도 해당 날짜를 가능한 날로 저장했는지 — 시간 투표 후보의 전제 조건.
     */
    public boolean hasAvailabilityOn(int dayIndex) {
        return participants.stream()
                .anyMatch(p -> p.getSelections().contains(dayIndex));
    }

    /** 아직 아무도 쓰지 않는 첫 색. 참여자를 지운 뒤 추가해도 남은 사람과 겹치지 않는다. */
    public int nextColorIndex() {
        for (int index = 0; index < ParticipantColor.getPresetColorCount(); index++) {
            String candidate = ParticipantColor.ofIndex(index).hexCode();
            if (participants.stream().noneMatch(p -> p.getColorHex().equalsIgnoreCase(candidate))) {
                return index;
            }
        }
        return participants.size();
    }

    /**
     * 일정 설명 — 앞뒤 공백을 자르고, 비어 있으면 지운다(null). 링크 공개 모델이라 누구나 바꿀 수 있다
     * (ADR datedate/domain/0011).
     */
    public void changeDescription(String newDescription) {
        String stripped = newDescription == null ? "" : newDescription.strip();
        if (stripped.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("Description cannot exceed " + MAX_DESCRIPTION_LENGTH + " characters");
        }
        this.description = stripped.isEmpty() ? null : stripped;
    }

    public void changeWeeks(int newWeeks) {
        if (newWeeks < 4 || newWeeks > EXTENDED_WEEKS) {
            throw new IllegalArgumentException("Weeks must be between 4 and " + EXTENDED_WEEKS);
        }
        this.weeks = newWeeks;
    }
}
