package me.singingsandhill.calendar.datedate.domain.location;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Location {

    private static final int MAX_NAME_LENGTH = 100;

    private Long id;
    private final Long scheduleId;
    private final String name;
    private final List<String> voters;
    private final LocalDateTime createdAt;

    public Location(Long scheduleId, String name) {
        this(null, scheduleId, name, new ArrayList<>(), LocalDateTime.now());
    }

    public Location(Long id, Long scheduleId, String name, List<String> voters, LocalDateTime createdAt) {
        validateName(name);
        this.id = id;
        this.scheduleId = scheduleId;
        this.name = name;
        this.voters = new ArrayList<>(voters);
        this.createdAt = createdAt;
    }

    private void validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Location name cannot be blank");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Location name cannot exceed " + MAX_NAME_LENGTH + " characters");
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getScheduleId() {
        return scheduleId;
    }

    public String getName() {
        return name;
    }

    public List<String> getVoters() {
        return Collections.unmodifiableList(voters);
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public int getVoteCount() {
        return voters.size();
    }

    public boolean hasVoter(String voterName) {
        return voters.stream()
                .anyMatch(v -> v.equalsIgnoreCase(voterName));
    }

    public void addVote(String voterName) {
        if (voterName == null || voterName.isBlank()) {
            throw new IllegalArgumentException("Voter name cannot be blank");
        }
        if (hasVoter(voterName)) {
            throw new IllegalStateException("Already voted for this location");
        }
        voters.add(voterName);
    }

    /** 참여자 이름 변경을 표에 반영한다. 새 이름의 표가 이미 있으면 하나로 합친다. */
    public void renameVoter(String oldName, String newName) {
        if (!hasVoter(oldName)) {
            return;
        }
        removeVote(oldName);
        if (!hasVoter(newName)) {
            addVote(newName);
        }
    }

    public void removeVote(String voterName) {
        voters.removeIf(v -> v.equalsIgnoreCase(voterName));
    }
}
