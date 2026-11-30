package me.singingsandhill.calendar.datedate.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import me.singingsandhill.calendar.datedate.application.dto.PopularItemDto;
import me.singingsandhill.calendar.datedate.domain.location.Location;
import me.singingsandhill.calendar.datedate.domain.location.LocationRepository;
import me.singingsandhill.calendar.datedate.domain.menu.Menu;
import me.singingsandhill.calendar.datedate.domain.menu.MenuRepository;

/**
 * 노출 기준(최소 2개 독립 일정 + 최소 2표 + 비속어 블록리스트 + 외부 URL 비노출) — ADR datedate/domain/0006, 0014.
 * 핵심 회귀: 0표 항목이 recency 보너스만으로 홈 인기 순위에 진입하던 문제(0006),
 * 단일 일정 집중 투표(개인 자택·오타)와 외부 UGC 링크가 홈·인사이트에 노출되던 문제(0014).
 * 정렬(표수 우선, 동점은 최근 등록 우선) — ADR datedate/domain/0012.
 */
class PopularityServiceTest {

    private final LocationRepository locationRepository = mock(LocationRepository.class);
    private final MenuRepository menuRepository = mock(MenuRepository.class);
    private final PopularityService service = new PopularityService(locationRepository, menuRepository);

    private static final LocalDateTime NOW = LocalDateTime.now();

    private Location location(long scheduleId, String name, int votes, LocalDateTime createdAt) {
        List<String> voters = IntStream.range(0, votes).mapToObj(i -> "voter" + i).toList();
        return new Location(scheduleId, scheduleId, name, voters, createdAt);
    }

    private Menu menu(long scheduleId, String name, String url, int votes, LocalDateTime createdAt) {
        List<String> voters = IntStream.range(0, votes).mapToObj(i -> "voter" + i).toList();
        return new Menu(scheduleId, scheduleId, name, url, voters, createdAt);
    }

    @Test
    @DisplayName("0표·1표 항목은 여러 일정에 걸쳐도 노출되지 않는다")
    void excludesItemsBelowVoteThreshold() {
        when(locationRepository.findAllOrderByPopularity()).thenReturn(List.of(
                location(1L, "아무도안뽑은곳", 0, NOW),
                location(2L, "아무도안뽑은곳", 0, NOW),
                location(1L, "한명만뽑은곳", 1, NOW),
                location(2L, "한명만뽑은곳", 0, NOW)));

        assertThat(service.getPopularLocations()).isEmpty();
    }

    @Test
    @DisplayName("단일 일정에 표가 몰린 항목(개인 자택·오타 등)은 표수가 많아도 노출되지 않는다 (ADR datedate/domain/0014)")
    void excludesSingleScheduleHighVoteItem() {
        when(locationRepository.findAllOrderByPopularity()).thenReturn(List.of(
                location(1L, "베니네집 (판교)", 8, NOW)));
        when(menuRepository.findAllOrderByPopularity()).thenReturn(List.of(
                menu(1L, "고기?", "https://naver.me/example", 5, NOW)));

        assertThat(service.getPopularLocations()).isEmpty();
        assertThat(service.getPopularMenus()).isEmpty();
    }

    @Test
    @DisplayName("2개 이상의 서로 다른 일정에서 합산 2표 이상을 받은 항목은 노출된다")
    void includesItemsMeetingScheduleAndVoteThresholds() {
        when(locationRepository.findAllOrderByPopularity()).thenReturn(List.of(
                location(1L, "강남역", 1, NOW.minusDays(40)),
                location(2L, "강남역", 1, NOW.minusDays(10))));

        assertThat(service.getPopularLocations())
                .extracting(PopularItemDto::name)
                .containsExactly("강남역");
    }

    @Test
    @DisplayName("대소문자·앞뒤 공백을 정규화해 집계 합산한 뒤 기준을 판정한다 (1표+1표 → 2표, 2일정)")
    void aggregatesSameNameWithTrimAndCaseBeforeThreshold() {
        when(locationRepository.findAllOrderByPopularity()).thenReturn(List.of(
                location(1L, " Gangnam ", 1, NOW.minusDays(3)),
                location(2L, "gangnam", 1, NOW.minusDays(1))));

        List<PopularItemDto> result = service.getPopularLocations();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).name()).isEqualTo("Gangnam");
        assertThat(result.get(0).totalVotes()).isEqualTo(2);
    }

    @Test
    @DisplayName("비속어 블록리스트 항목은 다중 일정·표수가 충족돼도 노출되지 않는다 (공백 우회 포함)")
    void excludesBlockedNamesRegardlessOfVotes() {
        when(menuRepository.findAllOrderByPopularity()).thenReturn(List.of(
                menu(1L, "ㅈㄴ맛있는거", null, 3, NOW),
                menu(2L, "ㅈㄴ맛있는거", null, 2, NOW),
                menu(1L, "존나 매운 떡볶이", null, 2, NOW),
                menu(2L, "존나 매운 떡볶이", null, 2, NOW),
                menu(1L, "마라탕", null, 2, NOW),
                menu(2L, "마라탕", null, 1, NOW)));

        assertThat(service.getPopularMenus())
                .extracting(PopularItemDto::name)
                .containsExactly("마라탕");
    }

    @Test
    @DisplayName("전부 기준 미달이면 빈 리스트를 반환한다 (InsightsService top null 경로)")
    void returnsEmptyWhenNothingQualifies() {
        when(locationRepository.findAllOrderByPopularity()).thenReturn(List.of(
                location(1L, "어디", 1, NOW)));
        when(menuRepository.findAllOrderByPopularity()).thenReturn(List.of(
                menu(1L, "뭐먹지", null, 0, NOW)));

        assertThat(service.getPopularLocations(1)).isEmpty();
        assertThat(service.getPopularMenus(1)).isEmpty();
    }

    @Test
    @DisplayName("필터 후 표수순 정렬과 limit 이 동작한다")
    void sortsAndLimitsAfterFiltering() {
        when(locationRepository.findAllOrderByPopularity()).thenReturn(List.of(
                location(1L, "삼표집", 2, NOW.minusDays(40)),
                location(2L, "삼표집", 1, NOW.minusDays(30)),
                location(1L, "십표집", 6, NOW.minusDays(40)),
                location(2L, "십표집", 4, NOW.minusDays(30)),
                location(1L, "단일일정팔표집", 8, NOW),        // 단일 일정 — 제외
                location(1L, "오표집", 3, NOW.minusDays(40)),
                location(2L, "오표집", 2, NOW.minusDays(30))));

        assertThat(service.getPopularLocations(2))
                .extracting(PopularItemDto::name)
                .containsExactly("십표집", "오표집");
    }

    @Test
    @DisplayName("표수가 많은 항목이 최근 등록된 적은 표수 항목보다 앞선다 — 화면의 표수와 순서 일치 (ADR datedate/domain/0012)")
    void ordersByVotesBeforeRecency() {
        when(menuRepository.findAllOrderByPopularity()).thenReturn(List.of(
                menu(1L, "마라탕", null, 2, NOW),
                menu(2L, "마라탕", null, 2, NOW),
                menu(1L, "곱창", null, 4, NOW.minusDays(40)),
                menu(2L, "곱창", null, 3, NOW.minusDays(40))));

        assertThat(service.getPopularMenus())
                .extracting(PopularItemDto::name)
                .containsExactly("곱창", "마라탕");
    }

    @Test
    @DisplayName("표수가 같으면 최근에 등록된 항목이 앞선다 (입력 순서와 무관)")
    void breaksVoteTiesByRecency() {
        when(locationRepository.findAllOrderByPopularity()).thenReturn(List.of(
                location(1L, "홍대", 3, NOW.minusDays(20)),
                location(2L, "홍대", 3, NOW.minusDays(20)),
                location(1L, "사당", 3, NOW.minusDays(10)),
                location(2L, "사당", 3, NOW.minusDays(1))));
        assertThat(service.getPopularLocations())
                .extracting(PopularItemDto::name)
                .containsExactly("사당", "홍대");

        when(locationRepository.findAllOrderByPopularity()).thenReturn(List.of(
                location(1L, "홍대", 3, NOW.minusDays(1)),
                location(2L, "홍대", 3, NOW.minusDays(10)),
                location(1L, "사당", 3, NOW.minusDays(20)),
                location(2L, "사당", 3, NOW.minusDays(20))));
        assertThat(service.getPopularLocations())
                .extracting(PopularItemDto::name)
                .containsExactly("홍대", "사당");
    }

    @Test
    @DisplayName("공개 인기 순위에서는 사용자가 입력한 메뉴 외부 URL 을 노출하지 않는다 (ADR datedate/domain/0014)")
    void stripsExternalMenuUrlsFromPublicRankings() {
        when(menuRepository.findAllOrderByPopularity()).thenReturn(List.of(
                menu(1L, "치킨", "https://naver.me/chicken", 2, NOW.minusDays(2)),
                menu(2L, "치킨", "https://baemin.example/chicken", 1, NOW)));

        List<PopularItemDto> result = service.getPopularMenus();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).url()).isNull();
        assertThat(result.get(0).totalVotes()).isEqualTo(3);
    }
}
