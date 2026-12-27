package me.singingsandhill.calendar.datedate.application.dto;

import java.time.LocalDateTime;

import me.singingsandhill.calendar.datedate.domain.menu.Menu;

public record PopularItemDto(
        String name,
        String url,
        int totalVotes,
        LocalDateTime latestCreatedAt
) {
    /** http(s) 스킴만 통과시키는 렌더링용 안전 URL (현재 공개 인기 순위는 null — ADR datedate/domain/0014). */
    public String safeUrl() {
        return Menu.isSafeHttpUrl(url) ? url.trim() : null;
    }
}
