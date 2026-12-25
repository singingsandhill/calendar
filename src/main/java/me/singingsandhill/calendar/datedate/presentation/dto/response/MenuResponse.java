package me.singingsandhill.calendar.datedate.presentation.dto.response;

import java.time.LocalDateTime;
import java.util.List;

import me.singingsandhill.calendar.datedate.domain.menu.Menu;

public record MenuResponse(
        Long id,
        String name,
        String url,
        List<String> voters,
        int voteCount,
        LocalDateTime createdAt
) {
    public static MenuResponse from(Menu menu) {
        return new MenuResponse(
                menu.getId(),
                menu.getName(),
                menu.getSafeUrl(),
                menu.getVoters(),
                menu.getVoteCount(),
                menu.getCreatedAt()
        );
    }
}
