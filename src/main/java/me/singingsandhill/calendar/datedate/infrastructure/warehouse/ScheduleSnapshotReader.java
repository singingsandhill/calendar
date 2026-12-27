package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;

/**
 * 웨어하우스 스냅샷용 읽기 전용 집계. JPQL 로 일정 목록 1회 + 하위 테이블별 GROUP BY 1회씩 읽어
 * 일정 단위로 합친다 — 엔티티 그래프를 끌어오지 않는다.
 *
 * <p>이름·URL·설명 본문 컬럼은 SELECT 하지 않는다 ({@link ScheduleSnapshotRow} 참고).
 */
public class ScheduleSnapshotReader {

    private final EntityManager entityManager;

    public ScheduleSnapshotReader(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public List<ScheduleSnapshotRow> readAll() {
        Map<Long, Integer> locations = countBySchedule(
                "SELECT l.schedule.id, COUNT(l) FROM LocationJpaEntity l GROUP BY l.schedule.id");
        Map<Long, Integer> locationVotes = countBySchedule(
                "SELECT v.location.schedule.id, COUNT(v) FROM LocationVoteJpaEntity v GROUP BY v.location.schedule.id");
        Map<Long, Integer> menus = countBySchedule(
                "SELECT m.schedule.id, COUNT(m) FROM MenuJpaEntity m GROUP BY m.schedule.id");
        Map<Long, Integer> menuVotes = countBySchedule(
                "SELECT v.menu.schedule.id, COUNT(v) FROM MenuVoteJpaEntity v GROUP BY v.menu.schedule.id");
        Map<Long, Integer> timeSlots = countBySchedule(
                "SELECT t.schedule.id, COUNT(t) FROM TimeSlotJpaEntity t GROUP BY t.schedule.id");
        Map<Long, Integer> timeSlotVotes = countBySchedule(
                "SELECT v.timeSlot.schedule.id, COUNT(v) FROM TimeSlotVoteJpaEntity v GROUP BY v.timeSlot.schedule.id");

        Map<Long, ParticipantStats> participants = new HashMap<>();
        List<Object[]> participantRows = entityManager.createQuery(
                "SELECT p.schedule.id, p.selections, p.updatedAt FROM ParticipantJpaEntity p", Object[].class)
                .getResultList();
        for (Object[] row : participantRows) {
            List<?> selections = (List<?>) row[1];
            participants.computeIfAbsent((Long) row[0], id -> new ParticipantStats())
                    .add(selections != null && !selections.isEmpty(), (LocalDateTime) row[2]);
        }

        List<Object[]> schedules = entityManager.createQuery(
                "SELECT s.id, s.owner.ownerId, s.year, s.month, s.weeks, s.createdAt, s.description "
                        + "FROM ScheduleJpaEntity s WHERE s.deletedAt IS NULL ORDER BY s.id", Object[].class)
                .getResultList();
        List<ScheduleSnapshotRow> result = new ArrayList<>(schedules.size());
        for (Object[] s : schedules) {
            Long id = (Long) s[0];
            String description = (String) s[6];
            ParticipantStats p = participants.getOrDefault(id, new ParticipantStats());
            result.add(new ScheduleSnapshotRow(
                    id,
                    sha256Hex((String) s[1]),
                    (Integer) s[2],
                    (Integer) s[3],
                    (Integer) s[4],
                    (LocalDateTime) s[5],
                    description != null && !description.isBlank(),
                    p.count,
                    p.withSelection,
                    p.lastUpdate,
                    locations.getOrDefault(id, 0),
                    locationVotes.getOrDefault(id, 0),
                    menus.getOrDefault(id, 0),
                    menuVotes.getOrDefault(id, 0),
                    timeSlots.getOrDefault(id, 0),
                    timeSlotVotes.getOrDefault(id, 0)));
        }
        return result;
    }

    /** 브라우저 {@code DDAnalytics.sha256Hex} (TextEncoder UTF-8 → SHA-256 → 소문자 hex) 와 같은 값. */
    static String sha256Hex(String value) {
        if (value == null) {
            return null;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private Map<Long, Integer> countBySchedule(String jpql) {
        Map<Long, Integer> counts = new HashMap<>();
        for (Object[] row : entityManager.createQuery(jpql, Object[].class).getResultList()) {
            counts.put((Long) row[0], ((Number) row[1]).intValue());
        }
        return counts;
    }

    private static final class ParticipantStats {
        private int count;
        private int withSelection;
        private LocalDateTime lastUpdate;

        private void add(boolean hasSelection, LocalDateTime updatedAt) {
            count++;
            if (hasSelection) {
                withSelection++;
            }
            if (updatedAt != null && (lastUpdate == null || updatedAt.isAfter(lastUpdate))) {
                lastUpdate = updatedAt;
            }
        }
    }
}
