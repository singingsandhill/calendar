package me.singingsandhill.calendar.datedate.infrastructure.persistence.entity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "schedules",
        uniqueConstraints = @UniqueConstraint(columnNames = {"owner_id", "`year`", "`month`"}))
public class ScheduleJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private OwnerJpaEntity owner;

    @Column(name = "`year`", nullable = false)
    private Integer year;

    @Column(name = "`month`", nullable = false)
    private Integer month;

    @Column(nullable = false)
    private Integer weeks;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    // 일정 설명 (ADR datedate/domain/0011) — null 허용, ddl-auto 가 기존 행을 null 로 둔 채 컬럼만 추가
    @Column(length = 500)
    private String description;

    // 삭제 후 30일 보관 (ADR datedate/domain/0018). 삭제하면 owner 를 비우고 여기에 옮겨 둔다 —
    // (owner_id, year, month) 유니크 제약에 걸리지 않아 같은 달을 다시 만들 수 있다.
    @Column
    private LocalDateTime deletedAt;

    @Column(length = 20)
    private String deletedOwnerId;

    @OneToMany(mappedBy = "schedule", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ParticipantJpaEntity> participants = new ArrayList<>();

    @OneToMany(mappedBy = "schedule", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<LocationJpaEntity> locations = new ArrayList<>();

    @OneToMany(mappedBy = "schedule", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<MenuJpaEntity> menus = new ArrayList<>();

    // 일정 삭제 시 시간 투표 후보 cascade 삭제 전용 (FK 위반 방지) — 조회는 TimeSlotJpaRepository 경유
    @OneToMany(mappedBy = "schedule", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<TimeSlotJpaEntity> timeSlots = new ArrayList<>();

    protected ScheduleJpaEntity() {
    }

    public ScheduleJpaEntity(OwnerJpaEntity owner, Integer year, Integer month, Integer weeks, LocalDateTime createdAt) {
        this.owner = owner;
        this.year = year;
        this.month = month;
        this.weeks = weeks;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public OwnerJpaEntity getOwner() {
        return owner;
    }

    public void setOwner(OwnerJpaEntity owner) {
        this.owner = owner;
    }

    public String getOwnerId() {
        return owner != null ? owner.getOwnerId() : null;
    }

    public Integer getYear() {
        return year;
    }

    public Integer getMonth() {
        return month;
    }

    public Integer getWeeks() {
        return weeks;
    }

    public void setWeeks(Integer weeks) {
        this.weeks = weeks;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public String getDeletedOwnerId() {
        return deletedOwnerId;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public void markDeleted(LocalDateTime when) {
        this.deletedOwnerId = getOwnerId();
        this.owner = null;
        this.deletedAt = when;
    }

    public void restore(OwnerJpaEntity restoredOwner) {
        this.owner = restoredOwner;
        this.deletedOwnerId = null;
        this.deletedAt = null;
    }

    public List<ParticipantJpaEntity> getParticipants() {
        return participants;
    }

    public void addParticipant(ParticipantJpaEntity participant) {
        participants.add(participant);
        participant.setSchedule(this);
    }

    public List<LocationJpaEntity> getLocations() {
        return locations;
    }

    public void addLocation(LocationJpaEntity location) {
        locations.add(location);
        location.setSchedule(this);
    }

    public List<MenuJpaEntity> getMenus() {
        return menus;
    }

    public void addMenu(MenuJpaEntity menu) {
        menus.add(menu);
        menu.setSchedule(this);
    }
}
