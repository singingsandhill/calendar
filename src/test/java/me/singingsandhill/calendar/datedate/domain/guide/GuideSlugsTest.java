package me.singingsandhill.calendar.datedate.domain.guide;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import me.singingsandhill.calendar.datedate.domain.usecase.UseCaseSlugs;

/**
 * /guides 슬러그 SSOT 불변식 가드.
 *
 * <p>정확 집합은 {@code SitemapServiceWhitelistTest} 가 고정하므로 여기서는 세션마다
 * 변하지 않는 불변식만 검증한다 — 슬러그 형식, 유일성, 날짜 정합(게시≤수정≤오늘),
 * use-case 슬러그와의 네임스페이스 비충돌. 날짜는 사이트맵 lastmod·Article JSON-LD·
 * 바이라인 3곳의 단일 진실원이라 어긋나면 신뢰 신호 전체가 오염된다 (ADR common/seo/0003).
 */
class GuideSlugsTest {

    @Test
    @DisplayName("최소 1개 기사가 등록돼 있고 how-to-pick-a-date 를 포함한다")
    void hasArticles() {
        assertThat(GuideSlugs.ALL).isNotEmpty();
        assertThat(GuideSlugs.contains("how-to-pick-a-date")).isTrue();
        assertThat(GuideSlugs.find("how-to-pick-a-date")).isPresent();
        assertThat(GuideSlugs.find("does-not-exist")).isEmpty();
    }

    @Test
    @DisplayName("슬러그는 kebab-case 이며 유일하다")
    void slugsAreKebabCaseAndUnique() {
        Set<String> seen = new HashSet<>();
        for (GuideSlug g : GuideSlugs.ALL) {
            assertThat(g.slug()).matches("[a-z]+(-[a-z]+)*");
            assertThat(seen.add(g.slug())).as("duplicate slug: " + g.slug()).isTrue();
        }
        // slugs() 는 ALL 의 순서를 그대로 반영한다 (허브 카드 순서 = 게시 순서)
        assertThat(GuideSlugs.slugs())
                .containsExactlyElementsOf(GuideSlugs.ALL.stream().map(GuideSlug::slug).toList());
    }

    @Test
    @DisplayName("게시일 ≤ 수정일 ≤ 오늘 (미래 날짜 금지)")
    void datesAreCoherent() {
        LocalDate today = LocalDate.now();
        for (GuideSlug g : GuideSlugs.ALL) {
            assertThat(g.published()).as(g.slug() + " published").isBeforeOrEqualTo(g.modified());
            assertThat(g.modified()).as(g.slug() + " modified").isBeforeOrEqualTo(today);
        }
    }

    @Test
    @DisplayName("use-case 슬러그와 충돌하지 않는다")
    void doesNotCollideWithUseCaseSlugs() {
        for (GuideSlug g : GuideSlugs.ALL) {
            assertThat(UseCaseSlugs.ALL).doesNotContain(g.slug());
        }
    }

    @Test
    @DisplayName("정선 8편(기존 5편 + 1주차 황금연휴 + 2주차 회비·정산 + 6주차 신년회) 유지 + 통합 7편 301 리다이렉트 맵은 중복 없이 유효한 대상 경로를 가리킨다 (ADR common/seo/0017, 0020)")
    void consolidatedFiveArticlesAndSevenRedirectsAreCoherent() {
        assertThat(GuideSlugs.slugs()).containsExactly(
                "how-to-pick-a-date",
                "scheduling-methods-compared",
                "wedding-invitation-gathering",
                "calendar-vs-poll-comparison",
                "last-minute-cancellation-etiquette",
                "golden-holidays-meetup-planning",
                "meetup-budget-and-noshow-rules",
                "new-year-party-scheduling");

        assertThat(GuideSlugs.REDIRECTS).hasSize(7);
        assertThat(GuideSlugs.REDIRECTS.keySet()).doesNotContainAnyElementsOf(GuideSlugs.slugs());

        for (var entry : GuideSlugs.REDIRECTS.entrySet()) {
            String slug = entry.getKey();
            String target = entry.getValue();
            assertThat(slug).matches("[a-z]+(-[a-z]+)*");
            assertThat(GuideSlugs.redirectTarget(slug)).contains(target);
            assertThat(target).startsWith("/");

            if (target.startsWith("/guides/")) {
                assertThat(GuideSlugs.contains(target.substring("/guides/".length()))).isTrue();
            } else if (target.startsWith("/use-cases/")) {
                assertThat(UseCaseSlugs.ALL).contains(target.substring("/use-cases/".length()));
            } else {
                assertThat(target).isEqualTo("/insights/trends");
            }
        }

        assertThat(GuideSlugs.redirectTarget("how-to-pick-a-date")).isEmpty();
        assertThat(GuideSlugs.redirectTarget("does-not-exist")).isEmpty();
    }

    @Test
    @DisplayName("모든 기사 imageFile 은 ko/en 정적 WebP 리소스가 실존하며 잘못된 파일명은 생성 단계에서 거부한다")
    void imageFilesExistForBothLocales() {
        for (GuideSlug g : GuideSlugs.ALL) {
            assertThat(g.imageFile()).as(g.slug() + " imageFile").endsWith(".webp");
            assertThat(new org.springframework.core.io.ClassPathResource("static/image/guide/ko/" + g.imageFile()).exists())
                    .as(g.slug() + " ko screenshot exists: " + g.imageFile())
                    .isTrue();
            assertThat(new org.springframework.core.io.ClassPathResource("static/image/guide/en/" + g.imageFile()).exists())
                    .as(g.slug() + " en screenshot exists: " + g.imageFile())
                    .isTrue();
        }

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                new GuideSlug("sample", LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 20), "og-image.jpg"))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                new GuideSlug("sample", LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 20), "../step4.webp"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
