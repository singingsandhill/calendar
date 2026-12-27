package me.singingsandhill.calendar.datedate.infrastructure.persistence.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import me.singingsandhill.calendar.datedate.infrastructure.persistence.entity.MenuJpaEntity;

public interface MenuJpaRepository extends JpaRepository<MenuJpaEntity, Long> {

    @Query("SELECT m FROM MenuJpaEntity m LEFT JOIN FETCH m.votes WHERE m.schedule.id = :scheduleId AND m.schedule.deletedAt IS NULL ORDER BY m.id")
    List<MenuJpaEntity> findAllByScheduleId(@Param("scheduleId") Long scheduleId);

    @Query("SELECT COUNT(m) > 0 FROM MenuJpaEntity m WHERE m.schedule.id = :scheduleId AND LOWER(m.name) = LOWER(:name)")
    boolean existsByScheduleIdAndName(@Param("scheduleId") Long scheduleId, @Param("name") String name);

    @Query("SELECT m FROM MenuJpaEntity m LEFT JOIN FETCH m.votes "
            + "WHERE m.schedule.deletedAt IS NULL ORDER BY SIZE(m.votes) DESC, m.createdAt DESC")
    List<MenuJpaEntity> findAllOrderByPopularity();

    @Query("SELECT COUNT(v) FROM MenuVoteJpaEntity v WHERE v.menu.schedule.deletedAt IS NULL")
    long countAllVotes();

    @Query("SELECT MAX(m.createdAt) FROM MenuJpaEntity m WHERE m.schedule.deletedAt IS NULL")
    Optional<LocalDateTime> findLatestActivity();

    long countByScheduleDeletedAtIsNull();
}
