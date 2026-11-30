package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import java.time.LocalDateTime;

/**
 * 일정 하나의 집계 스냅샷 — 웨어하우스로 나가는 유일한 도메인 데이터 형태.
 *
 * <p>사람 이름(참여자·투표자), 장소·메뉴 이름과 URL, 일정 설명 본문, owner 슬러그 원문은 담지 않는다.
 * owner 는 브라우저 {@code DDAnalytics.sha256Hex(ownerId)} 와 같은 SHA-256 hex 로만 내보내
 * GA4 {@code owner_dashboard_viewed.owner_id_hash} 와 조인할 수 있게 한다.
 * GA4 이벤트와는 {@code schedule_id}(dataLayer {@code schedule_id} = 이 DB id)로 조인한다.
 */
public record ScheduleSnapshotRow(
        long scheduleId,
        String ownerIdHash,
        int year,
        int month,
        int weeks,
        LocalDateTime createdAt,
        boolean hasDescription,
        int participantCount,
        int participantsWithSelection,
        LocalDateTime lastParticipantUpdate,
        int locationCount,
        int locationVoteCount,
        int menuCount,
        int menuVoteCount,
        int timeSlotCount,
        int timeSlotVoteCount
) {}
