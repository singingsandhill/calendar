package me.singingsandhill.calendar.datedate.domain.guide;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * /guides 에디토리얼 허브 기사 슬러그의 단일 진실원 (SSOT).
 *
 * <p>여기 등록하면 라우팅({@code GuidesController})·사이트맵·푸터 내비가 자동 반영된다
 * (use-case 의 {@code UseCaseSlugs} 패턴). 슬러그는 반드시 대응 템플릿
 * ({@code templates/guides/<slug>.html})·메시지 키 블록({@code guides.article.<slug>.*})과
 * 같은 커밋에서만 추가한다 — 템플릿 없는 슬러그는 렌더링 시 500 이 된다.
 *
 * <p>published 는 실제 첫 공개(라이브 배포)일이다 — 2편 09-19 빌드, 3편 10-04 배포.
 * 2026-11-28 에 기존 12편을 정선 5편으로 통합 개편하고 나머지 7편은 {@link #REDIRECTS} 로
 * 영구 301 리다이렉트한다 (ADR common/seo/0017).
 */
public final class GuideSlugs {

    private static final LocalDate REVAMP_DATE = LocalDate.of(2026, 11, 28);

    public static final List<GuideSlug> ALL = List.of(
            new GuideSlug("how-to-pick-a-date",
                    LocalDate.of(2026, 9, 19), REVAMP_DATE, "step6.webp"),
            new GuideSlug("scheduling-methods-compared",
                    LocalDate.of(2026, 9, 19), REVAMP_DATE, "step3.webp"),
            new GuideSlug("wedding-invitation-gathering",
                    LocalDate.of(2026, 10, 4), REVAMP_DATE, "step2-description.webp"),
            new GuideSlug("calendar-vs-poll-comparison",
                    LocalDate.of(2026, 10, 4), REVAMP_DATE, "step4.webp"),
            new GuideSlug("last-minute-cancellation-etiquette",
                    LocalDate.of(2026, 10, 4), REVAMP_DATE, "step4.webp"),
            new GuideSlug("golden-holidays-meetup-planning",
                    LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 27), "step2-description.webp"),
            new GuideSlug("meetup-budget-and-noshow-rules",
                    LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 20), "step5.webp"),
            new GuideSlug("new-year-party-scheduling",
                    LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 27), "step4.webp")
    );

    /**
     * 12편 → 5편 통합 시 제거된 옛 슬러그 7건의 영구(301) 리다이렉트 대상 (ADR common/seo/0017).
     *
     * <p>기존 외부 링크·검색엔진 색인 신호를 주제별 대표 문서로 승계한다.
     * 여기에 없는 미지 슬러그는 여전히 HTTP 404 를 반환한다 (ADR datedate/domain/0008).
     */
    public static final Map<String, String> REDIRECTS = Map.ofEntries(
            Map.entry("meeting-place-and-budget", "/guides/how-to-pick-a-date"),
            Map.entry("annual-dinner-scheduling", "/guides/how-to-pick-a-date"),
            Map.entry("group-poll-best-practices", "/guides/how-to-pick-a-date"),
            Map.entry("timezone-coordination", "/guides/scheduling-methods-compared"),
            Map.entry("weekend-vs-weekday-meetup", "/insights/trends"),
            Map.entry("scheduling-etiquette", "/guides/last-minute-cancellation-etiquette"),
            Map.entry("study-team-project-management", "/use-cases/study-group")
    );

    private GuideSlugs() {
    }

    public static List<String> slugs() {
        return ALL.stream().map(GuideSlug::slug).toList();
    }

    public static Optional<GuideSlug> find(String slug) {
        return ALL.stream().filter(g -> g.slug().equals(slug)).findFirst();
    }

    public static Optional<String> redirectTarget(String slug) {
        return Optional.ofNullable(REDIRECTS.get(slug));
    }

    public static boolean contains(String slug) {
        return find(slug).isPresent();
    }
}
