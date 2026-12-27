package me.singingsandhill.calendar.common.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * head(seo) 렌더링 스모크 가드.
 *
 * <p>{@code fragments/head.html} 은 {@code ${seo.*()}} 를 null 가드 없이 호출하므로,
 * 컨트롤러가 {@code seo} 모델 속성을 빠뜨리면 SpEL 예외 → 500 이 난다 (2026-08-16
 * SEO 점검 §4-3). 이 테스트는 head(seo) 를 쓰는 무인증 도달 가능 전 라우트를 실제
 * 렌더링해 그 회귀를 잡는다.
 *
 * <p>단언 2개의 역할: ① 5xx 미만 — seo 누락 시 MvcExceptionHandler 가 error/5xx 를
 * 500 으로 렌더링하므로 여기서 걸린다. ② og:site_name 마커 — error 페이지 인라인
 * head 에는 없고 공용 head(seo) 에만 있으므로, 라우트가 조용히 에러 뷰로 빠진
 * 경우(4xx 포함)를 잡는다. 인증 필요 라우트(/me, /recap/**)와 데이터 필요 라우트
 * (run/member 상세)는 각자의 컨트롤러 테스트가 렌더링을 검증한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HeadSeoSmokeTest {

    @Autowired
    private MockMvc mockMvc;

    @ParameterizedTest(name = "GET {0} → head(seo) 렌더링, 5xx 아님")
    @ValueSource(strings = {
            "/",
            "/guide",
            "/about",
            "/contact",
            "/privacy",
            "/terms",
            "/faq",
            "/tools",
            "/tools/date-diff",
            "/tools/korean-holidays",
            "/tools/d-day",
            "/tools/split-bill",
            "/insights/trends",
            "/use-cases/friend-meetup",
            "/use-cases/team-meeting",
            "/use-cases/travel-planning",
            "/use-cases/study-group",
            "/use-cases/club-activity",
            "/guides",
            "/guides/how-to-pick-a-date",
            "/guides/golden-holidays-meetup-planning",
            "/guides/meetup-budget-and-noshow-rules",
            "/guides/new-year-party-scheduling",
            "/login",
            "/smoke-owner-guard",          // 미존재 owner: 404 + 빈 대시보드 렌더 (ADR datedate/domain/0004)
            "/smoke-owner-guard/2026/8",   // 미존재 일정: schedule/create 렌더
            "/runners",
            "/runners/runs",
            "/runners/members",
            "/runners/announce",
            "/runners/runs/new",
            "/runners/admin/login",
    })
    void headFragmentRendersWithSeo(String path) throws Exception {
        MvcResult result = mockMvc.perform(get(path)).andReturn();

        assertThat(result.getResponse().getStatus())
                .as("GET %s 가 5xx — 대개 컨트롤러의 seo 모델 속성 누락", path)
                .isLessThan(500);
        assertThat(result.getResponse().getContentAsString())
                .as("GET %s 응답에 head(seo) 마커(og:site_name) 없음 — 에러 뷰로 빠졌거나 head 미사용", path)
                .contains("property=\"og:site_name\" content=\"DateDate\"");
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("keywords 미설정(noindex) 페이지는 빈 keywords 메타를 내지 않는다")
    void noindexPage_omitsEmptyKeywordsMeta() throws Exception {
        String login = mockMvc.perform(get("/login"))
                .andReturn().getResponse().getContentAsString();
        assertThat(login).doesNotContain("name=\"keywords\"");

        String home = mockMvc.perform(get("/"))
                .andReturn().getResponse().getContentAsString();
        assertThat(home).contains("name=\"keywords\"");
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("헤더 EN 토글 rel/hreflang 과 EN robots 메타가 양방향 코어 7페이지 vs KO 단독 콘텐츠·도구 페이지로 정확히 분리된다 (ADR common/seo/0016, 0019, 0020)")
    void headerToggleAndEnRobotsFollowBilingualPolicy() throws Exception {
        for (String path : java.util.List.of("/", "/guide", "/about", "/contact", "/privacy", "/terms", "/faq")) {
            String ko = mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString();
            assertThat(ko).as("%s ko head hreflang", path).contains("hreflang=\"en\"");
            assertThat(ko).as("%s ko header toggle alternate", path)
                    .contains("rel=\"alternate\"")
                    .contains("aria-label=\"English\"");

            String en = mockMvc.perform(get(path).param("lang", "en")).andReturn().getResponse().getContentAsString();
            assertThat(en).as("%s en robots", path).contains("<meta name=\"robots\" content=\"index, follow\">");
        }

        for (String path : java.util.List.of(
                "/tools", "/tools/date-diff", "/tools/korean-holidays", "/tools/d-day", "/tools/split-bill",
                "/insights/trends", "/guides",
                "/guides/last-minute-cancellation-etiquette", "/guides/golden-holidays-meetup-planning",
                "/use-cases", "/use-cases/friend-meetup")) {
            String ko = mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString();
            assertThat(ko).as("%s ko no hreflang", path).doesNotContain("hreflang=\"en\"");
            assertThat(ko).as("%s ko EN toggle nofollow", path).doesNotContain("rel=\"alternate\"");

            String en = mockMvc.perform(get(path).param("lang", "en")).andReturn().getResponse().getContentAsString();
            assertThat(en).as("%s en noindex", path).contains("<meta name=\"robots\" content=\"noindex, follow\">");
            assertThat(en).as("%s en no hreflang", path).doesNotContain("hreflang=\"en\"");
        }
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("영어 Accept-Language 브라우저·심사 크롤러가 베어 URL 접속 시에도 한국어 + index, follow + 자기 canonical 을 받는다 (ADR common/i18n/0004)")
    void bareKoreanUrlsIgnoreEnAcceptLanguageHeader() throws Exception {
        for (String path : java.util.List.of(
                "/", "/about", "/contact", "/guides", "/guides/how-to-pick-a-date",
                "/use-cases", "/use-cases/friend-meetup",
                "/tools", "/tools/date-diff", "/tools/korean-holidays", "/tools/d-day", "/tools/split-bill",
                "/insights/trends")) {
            MvcResult result = mockMvc.perform(get(path).header("Accept-Language", "en-US,en;q=0.9"))
                    .andReturn();
            String html = result.getResponse().getContentAsString();
            String expectedCanonical = "https://datedate.site" + path;

            assertThat(result.getResponse().getStatus()).as("%s HTTP 200", path).isEqualTo(200);
            assertThat(result.getResponse().getHeader("Content-Language"))
                    .as("%s Content-Language", path).isEqualTo("ko");
            assertThat(html).as("%s html lang=ko", path).contains("lang=\"ko\"");
            if (!"/insights/trends".equals(path)) {
                // /insights/trends 는 빈 테스트 DB(hasData=false)에서 의도적으로 noindex 강등
                assertThat(html).as("%s robots index, follow", path)
                        .contains("<meta name=\"robots\" content=\"index, follow\">");
            }
            assertThat(html).as("%s Korean self-canonical", path)
                    .contains("<link rel=\"canonical\" href=\"" + expectedCanonical + "\">");
        }
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("google-adsense-account 소유권 메타는 렌더하되 adsense.client 미설정 시 adsbygoogle.js 는 로드하지 않는다 (ADR common/seo/0018)")
    void adsenseOwnershipMetaRenderedWithoutLoadingAdsbygoogleScript() throws Exception {
        for (String path : java.util.List.of("/", "/guides/how-to-pick-a-date")) {
            String html = mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString();
            assertThat(html).as("%s google-adsense-account meta", path)
                    .contains("name=\"google-adsense-account\"")
                    .contains("content=\"ca-pub-7334667748813914\"");
            assertThat(html).as("%s adsbygoogle.js stays disabled pre-approval", path)
                    .doesNotContain("adsbygoogle.js");
        }
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("영문 코어 7페이지 전체에서 KO 단독 콘텐츠·도구(?lang=en, noindex) 링크는 모두 rel=nofollow 를 붙이고 한국어 페이지는 붙이지 않는다")
    void englishCorePagesMarkKoOnlyContentLinksNofollow() throws Exception {
        java.util.List<String> koOnlyPrefixes = java.util.List.of(
                "/guides", "/use-cases", "/tools", "/insights/trends");
        java.util.regex.Pattern anchorPattern = java.util.regex.Pattern.compile("<a\\s+[^>]*href=\"([^\"]+)\"[^>]*>");

        for (String corePath : java.util.List.of("/", "/guide", "/about", "/contact", "/faq", "/privacy", "/terms")) {
            String enHtml = mockMvc.perform(get(corePath).param("lang", "en"))
                    .andReturn().getResponse().getContentAsString();
            java.util.regex.Matcher m = anchorPattern.matcher(enHtml);
            int checked = 0;
            while (m.find()) {
                String href = m.group(1);
                String pathOnly = href.split("[?#]")[0];
                boolean isKoOnly = koOnlyPrefixes.stream()
                        .anyMatch(pref -> pathOnly.equals(pref) || pathOnly.startsWith(pref + "/"));
                if (isKoOnly) {
                    assertThat(m.group(0))
                            .as("EN %s link to noindex %s must carry rel=nofollow", corePath, href)
                            .contains("rel=\"nofollow\"");
                    checked++;
                }
            }
            assertThat(checked).as("EN %s should have checked KO-only links", corePath).isGreaterThan(0);
        }

        String koHome = mockMvc.perform(get("/"))
                .andReturn().getResponse().getContentAsString();
        for (String target : java.util.List.of("/guides", "/use-cases", "/tools", "/tools/date-diff", "/insights/trends")) {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("<a\\s+[^>]*href=\"" + java.util.regex.Pattern.quote(target) + "\"[^>]*>")
                    .matcher(koHome);
            assertThat(m.find()).as("KO home should contain link to %s", target).isTrue();
            assertThat(m.group()).as("KO canonical link to %s must not carry rel=nofollow", target)
                    .doesNotContain("nofollow");
        }
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("EN /insights/trends 부제는 숨겨진 인기 장소·메뉴를 약속하지 않으며, ad-slot 은 하드코딩 한글 aria-label 이 없다")
    void englishInsightsSubtitleAndAdSlotLocalization() throws Exception {
        String enTrends = mockMvc.perform(get("/insights/trends").param("lang", "en"))
                .andReturn().getResponse().getContentAsString();
        assertThat(enTrends)
                .doesNotContain("most popular venues and menus")
                .contains("usage statistics");

        String adSlotTemplate = new String(
                new org.springframework.core.io.ClassPathResource("templates/fragments/ad-slot.html")
                        .getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(adSlotTemplate)
                .doesNotContain("aria-label=\"광고\"")
                .contains("aria-label=#{ad.aria.label}");
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("활성 언어 토글은 자기 링크(?lang=ko/?lang=en)를 내지 않아 불필요한 ?lang=ko 중복 크롤·색인을 차단한다")
    void activeLanguageToggleOmitsSelfQueryLink() throws Exception {
        for (String path : java.util.List.of("/", "/tools/korean-holidays", "/guides/how-to-pick-a-date")) {
            String ko = mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString();
            assertThat(ko).as("KO %s must not emit redundant ?lang=ko link", path)
                    .doesNotContain("href=\"?lang=ko\"")
                    .contains("href=\"?lang=en\"")
                    .contains("aria-current=\"true\"");

            String en = mockMvc.perform(get(path).param("lang", "en")).andReturn().getResponse().getContentAsString();
            assertThat(en).as("EN %s emits ?lang=ko switch link and omits self ?lang=en", path)
                    .contains("href=\"?lang=ko\"")
                    .doesNotContain("href=\"?lang=en\"")
                    .contains("aria-current=\"true\"");
        }
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("모든 공개 콘텐츠·정책·도구·허브 페이지는 공통 breadcrumb 와 main-content 랜드마크를 일관되게 렌더한다")
    void allPublicSubPagesShareBreadcrumbAndMainContentLandmark() throws Exception {
        for (String path : java.util.List.of(
                "/about", "/contact", "/privacy", "/terms", "/guide", "/faq",
                "/guides", "/guides/how-to-pick-a-date",
                "/use-cases", "/use-cases/friend-meetup",
                "/tools", "/tools/date-diff", "/tools/korean-holidays", "/tools/d-day", "/tools/split-bill",
                "/insights/trends")) {
            String html = mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString();
            assertThat(html).as("%s has <nav class=breadcrumb>", path).contains("<nav class=\"breadcrumb\"");
            assertThat(html).as("%s has id=main-content", path).contains("id=\"main-content\"");
        }
    }
}
