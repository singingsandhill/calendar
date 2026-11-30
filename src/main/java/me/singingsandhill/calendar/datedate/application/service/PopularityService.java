package me.singingsandhill.calendar.datedate.application.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import me.singingsandhill.calendar.datedate.application.dto.PopularItemDto;
import me.singingsandhill.calendar.datedate.domain.location.Location;
import me.singingsandhill.calendar.datedate.domain.location.LocationRepository;
import me.singingsandhill.calendar.datedate.domain.menu.Menu;
import me.singingsandhill.calendar.datedate.domain.menu.MenuRepository;

@Service
@Transactional(readOnly = true)
public class PopularityService {

    private static final int DEFAULT_LIMIT = 5;

    /** 표수 내림차순, 동점이면 최근 등록 우선 — 화면에 보이는 표수와 순서가 어긋나지 않게 (ADR datedate/domain/0012) */
    private static final Comparator<AggregatedItem> BY_VOTES_THEN_RECENCY =
            Comparator.comparingInt(AggregatedItem::totalVotes).reversed()
                    .thenComparing(AggregatedItem::latestCreatedAt, Comparator.reverseOrder());

    /**
     * 노출 기준 — ADR datedate/domain/0006, 0014.
     * 최소 2개 독립 일정 + 최소 2표: 단일 모임의 사적 장소명·오타·소규모 상호 노출을 차단.
     * 블록리스트: 명백한 비속어 토큰만 — 자모 변형 우회는 막지 못하는 best-effort.
     */
    private static final int MIN_EXPOSURE_VOTES = 2;
    private static final int MIN_DISTINCT_SCHEDULES = 2;
    private static final List<String> BLOCKED_TOKENS = List.of(
            "시발", "씨발", "ㅅㅂ", "ㅆㅂ", "병신", "지랄", "좆", "존나", "ㅈㄴ", "썅", "개새끼"
    );

    private final LocationRepository locationRepository;
    private final MenuRepository menuRepository;

    public PopularityService(LocationRepository locationRepository,
                             MenuRepository menuRepository) {
        this.locationRepository = locationRepository;
        this.menuRepository = menuRepository;
    }

    public List<PopularItemDto> getPopularLocations() {
        return getPopularLocations(DEFAULT_LIMIT);
    }

    public List<PopularItemDto> getPopularLocations(int limit) {
        List<Location> all = locationRepository.findAllOrderByPopularity();
        return aggregateLocationsByName(all, limit);
    }

    public List<PopularItemDto> getPopularMenus() {
        return getPopularMenus(DEFAULT_LIMIT);
    }

    public List<PopularItemDto> getPopularMenus(int limit) {
        List<Menu> all = menuRepository.findAllOrderByPopularity();
        return aggregateMenusByName(all, limit);
    }

    private List<PopularItemDto> aggregateLocationsByName(List<Location> locations, int limit) {
        Map<String, AggregatedItem> aggregated = new HashMap<>();

        for (Location location : locations) {
            String trimmedName = location.getName().trim();
            String key = trimmedName.toLowerCase();
            aggregated.compute(key, (k, existing) -> merge(
                    existing, trimmedName, location.getScheduleId(), location.getVoteCount(), location.getCreatedAt()));
        }

        return toPopularItems(aggregated, limit);
    }

    private List<PopularItemDto> aggregateMenusByName(List<Menu> menus, int limit) {
        Map<String, AggregatedItem> aggregated = new HashMap<>();

        for (Menu menu : menus) {
            String trimmedName = menu.getName().trim();
            String key = trimmedName.toLowerCase();
            aggregated.compute(key, (k, existing) -> merge(
                    existing, trimmedName, menu.getScheduleId(), menu.getVoteCount(), menu.getCreatedAt()));
        }

        return toPopularItems(aggregated, limit);
    }

    private AggregatedItem merge(AggregatedItem existing, String displayName,
                                 Long scheduleId, int votes, LocalDateTime createdAt) {
        if (existing == null) {
            Set<Long> schedules = new HashSet<>();
            if (scheduleId != null) {
                schedules.add(scheduleId);
            }
            return new AggregatedItem(displayName, votes, createdAt, schedules);
        }
        Set<Long> schedules = new HashSet<>(existing.scheduleIds);
        if (scheduleId != null) {
            schedules.add(scheduleId);
        }
        LocalDateTime latest = existing.latestCreatedAt.isAfter(createdAt) ? existing.latestCreatedAt : createdAt;
        return new AggregatedItem(existing.name, existing.totalVotes + votes, latest, schedules);
    }

    /** 공개 인기 순위에는 사용자 입력 외부 URL 을 싣지 않는다 (ADR datedate/domain/0014). */
    private List<PopularItemDto> toPopularItems(Map<String, AggregatedItem> aggregated, int limit) {
        return aggregated.values().stream()
                .filter(this::isExposable)
                .sorted(BY_VOTES_THEN_RECENCY)
                .limit(limit)
                .map(item -> new PopularItemDto(item.name, null, item.totalVotes, item.latestCreatedAt))
                .collect(Collectors.toList());
    }

    /** 집계 합산 후 판정 — 서로 다른 일정 2곳 이상 + 합산 2표 이상, 블록리스트는 표수와 무관하게 제외 */
    private boolean isExposable(AggregatedItem item) {
        if (item.scheduleIds.size() < MIN_DISTINCT_SCHEDULES || item.totalVotes < MIN_EXPOSURE_VOTES) {
            return false;
        }
        String normalized = item.name.toLowerCase().replaceAll("\\s+", "");
        return BLOCKED_TOKENS.stream().noneMatch(normalized::contains);
    }

    private record AggregatedItem(String name, int totalVotes, LocalDateTime latestCreatedAt, Set<Long> scheduleIds) {}
}
