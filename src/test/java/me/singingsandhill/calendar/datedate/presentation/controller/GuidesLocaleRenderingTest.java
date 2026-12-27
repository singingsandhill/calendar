package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import me.singingsandhill.calendar.datedate.domain.guide.GuideSlugs;

/**
 * /guides 기사 렌더링 가드 (AdSense 저가치 콘텐츠 3차 대응의 핵심 산출물 검증).
 *
 * <p>기사 본문 키는 자유형(free-form)이라 {@code UseCaseContentCompletenessTest} 식
 * 키 열거가 불가능하다 — 대신 렌더링된 본문의 분량 하한·로케일 마커·미해석 키 부재를
 * 고정한다. 섹션 하나가 조용히 빠지면(키 누락) 분량 하한이 잡고, 로케일 누수는 마커
 * 부재/혼입이 잡는다. 슬러그가 SSOT 에 추가됐는데 마커 등록이 없으면 즉시 실패한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GuidesLocaleRenderingTest {

    /** 기사 분량 하한 — 목표 ko 4,000~5,500자 / en 1,200~1,800단어에서 크롬·마크업 손실을 감안한 값. */
    private static final int KO_MIN_VISIBLE_CHARS = 3_800;
    private static final int EN_MIN_VISIBLE_WORDS = 1_100;

    /** slug → {고유 ko 마커, 고유 en 마커}. 7개 정선 기사 간 서로 겹치지 않는 문구여야 한다. */
    private static final Map<String, String[]> MARKERS = Map.ofEntries(
            Map.entry("how-to-pick-a-date", new String[] {"리드타임", "lead time"}),
            Map.entry("scheduling-methods-compared", new String[] {"준비 비용", "spreadsheet"}),
            Map.entry("wedding-invitation-gathering", new String[] {"D-30 골든타임", "D-30 window"}),
            Map.entry("calendar-vs-poll-comparison", new String[] {"폐쇄형 캘린더", "closed calendar ecosystem"}),
            Map.entry("last-minute-cancellation-etiquette", new String[] {"대안 일시 3개", "three alternative slots"}),
            Map.entry("golden-holidays-meetup-planning", new String[] {"징검다리 연차", "bridge-leave"}),
            Map.entry("meetup-budget-and-noshow-rules", new String[] {"100원 단위 올림", "100-KRW rounding"}),
            Map.entry("new-year-party-scheduling", new String[] {"신년회 골든타임", "kickoff meetings"})
    );

    @Autowired
    private MockMvc mockMvc;

    static Stream<String> slugs() {
        return GuideSlugs.slugs().stream();
    }

    static Stream<org.junit.jupiter.params.provider.Arguments> consolidatedRedirects() {
        return Stream.of(
                org.junit.jupiter.params.provider.Arguments.of("meeting-place-and-budget", "/guides/how-to-pick-a-date"),
                org.junit.jupiter.params.provider.Arguments.of("annual-dinner-scheduling", "/guides/how-to-pick-a-date"),
                org.junit.jupiter.params.provider.Arguments.of("group-poll-best-practices", "/guides/how-to-pick-a-date"),
                org.junit.jupiter.params.provider.Arguments.of("timezone-coordination", "/guides/scheduling-methods-compared"),
                org.junit.jupiter.params.provider.Arguments.of("weekend-vs-weekday-meetup", "/insights/trends"),
                org.junit.jupiter.params.provider.Arguments.of("scheduling-etiquette", "/guides/last-minute-cancellation-etiquette"),
                org.junit.jupiter.params.provider.Arguments.of("study-team-project-management", "/use-cases/study-group")
        );
    }

    @ParameterizedTest(name = "[{index}] /guides/{0} (ko)")
    @MethodSource("slugs")
    @DisplayName("기사 ko — 200 + 전용 뷰 + 분량 하한 + 고유 마커 + 제품 스크린샷 + KO-only 메타(no hreflang)")
    void articleKorean(String slug) throws Exception {
        String[] markers = MARKERS.get(slug);
        assertThat(markers).as("MARKERS 에 %s 등록 필요 (SSOT 추가 시 함께)", slug).isNotNull();

        MvcResult result = mockMvc.perform(get("/guides/" + slug))
                .andExpect(status().isOk())
                .andExpect(view().name("guides/" + slug))
                .andReturn();

        String html = result.getResponse().getContentAsString();
        assertThat(html).contains("lang=\"ko\"");
        assertThat(html).contains("<meta name=\"robots\" content=\"index, follow\">");
        assertThat(html).doesNotContain("hreflang=\"en\"");
        assertThat(html).doesNotContain("property=\"og:locale:alternate\"");
        assertThat(html).contains("\"@type\": \"Article\"").contains("datePublished");
        assertThat(html).as("%s byline links to /about", slug)
                .contains("class=\"guides-byline-author\"")
                .contains("href=\"/about\"");
        assertThat(html).as("%s Article JSON-LD author.url points to /about", slug)
                .contains("\"url\": \"https://datedate.site/about\"");

        // 각 기사는 실제 DateDate WebP 스크린샷을 1장 이상 포함하고 서빙 가능해야 한다
        Matcher img = Pattern.compile("<img[^>]*class=\"guide-shot-img\"[^>]*src=\"([^\"]+)\"[^>]*>").matcher(html);
        java.util.List<String> renderedShots = new java.util.ArrayList<>();
        while (img.find()) {
            String src = img.group(1);
            assertThat(src).contains("/image/guide/ko/step");
            mockMvc.perform(get(src))
                    .andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                            .content().contentType("image/webp"));
            renderedShots.add(src.replaceFirst("-[0-9a-f]{32}\\.webp$", ".webp"));
        }
        assertThat(renderedShots).as("%s ko 스크린샷 수", slug).isNotEmpty();

        // Article JSON-LD image 는 해당 기사 본문에 실제로 렌더되는 WebP 스크린샷을 가리키며 og:image 는 유지한다
        Matcher jsonLdImage = Pattern.compile("\"image\":\\s*\"(https://datedate\\.site([^\"]+))\"").matcher(html);
        assertThat(jsonLdImage.find()).as("%s Article JSON-LD image 존재", slug).isTrue();
        assertThat(jsonLdImage.group(1))
                .as("%s ko Article JSON-LD image", slug)
                .startsWith("https://datedate.site/image/guide/ko/")
                .endsWith(".webp");
        String koImagePath = jsonLdImage.group(2);
        assertThat(renderedShots)
                .as("%s ko Article JSON-LD image 경로가 본문 스크린샷과 일치해야 한다", slug)
                .contains(koImagePath);
        mockMvc.perform(get(koImagePath))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().contentType("image/webp"));
        assertThat(html).contains("<meta property=\"og:image\" content=\"https://datedate.site/og-image.jpg\">");

        String text = visibleText(html);
        assertThat(text.length())
                .as("%s ko 본문 분량 (실측 %d자)", slug, text.length())
                .isGreaterThanOrEqualTo(KO_MIN_VISIBLE_CHARS);
        assertThat(text).contains(markers[0]);
        assertThat(text).contains("DateDate");
        assertThat(text).contains("2026");
        if (text.contains("2,877")) {
            assertThat(text).as("%s 2,877 수치 인용 시 기준 시점 명시", slug).contains("2026년 11월 기준");
        }
        assertThat(text).doesNotContain("??guides").doesNotContain("??seo.guides");
        assertThat(text).as("%s raw markdown syntax must not leak into rendered text", slug)
                .doesNotContain("**")
                .doesNotContain("`");
    }

    @ParameterizedTest(name = "[{index}] /guides/{0} (en)")
    @MethodSource("slugs")
    @DisplayName("기사 en — 200 영어 본문 + noindex + no hreflang + 단어 수 하한 + ko 마커 부재")
    void articleEnglish(String slug) throws Exception {
        String[] markers = MARKERS.get(slug);
        assertThat(markers).isNotNull();

        MvcResult result = mockMvc.perform(get("/guides/" + slug).param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn();

        String html = result.getResponse().getContentAsString();
        assertThat(html).contains("lang=\"en\"");
        assertThat(html).contains("<meta name=\"robots\" content=\"noindex, follow\">");
        assertThat(html).doesNotContain("hreflang=\"en\"");
        assertThat(html).doesNotContain("property=\"og:locale:alternate\"");

        Matcher img = Pattern.compile("<img[^>]*class=\"guide-shot-img\"[^>]*src=\"([^\"]+)\"[^>]*>").matcher(html);
        java.util.List<String> renderedShots = new java.util.ArrayList<>();
        while (img.find()) {
            String src = img.group(1);
            assertThat(src).contains("/image/guide/en/step");
            mockMvc.perform(get(src))
                    .andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                            .content().contentType("image/webp"));
            renderedShots.add(src.replaceFirst("-[0-9a-f]{32}\\.webp$", ".webp"));
        }
        assertThat(renderedShots).as("%s en 스크린샷 수", slug).isNotEmpty();

        Matcher jsonLdImage = Pattern.compile("\"image\":\\s*\"(https://datedate\\.site([^\"]+))\"").matcher(html);
        assertThat(jsonLdImage.find()).as("%s en Article JSON-LD image 존재", slug).isTrue();
        assertThat(jsonLdImage.group(1))
                .as("%s en Article JSON-LD image", slug)
                .startsWith("https://datedate.site/image/guide/en/")
                .endsWith(".webp");
        String enImagePath = jsonLdImage.group(2);
        assertThat(renderedShots)
                .as("%s en Article JSON-LD image 경로가 본문 스크린샷과 일치해야 한다", slug)
                .contains(enImagePath);
        mockMvc.perform(get(enImagePath))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().contentType("image/webp"));

        String text = visibleText(html);
        int words = text.split("\\s+").length;
        assertThat(words)
                .as("%s en 본문 단어 수 (실측 %d)", slug, words)
                .isGreaterThanOrEqualTo(EN_MIN_VISIBLE_WORDS);
        assertThat(text.toLowerCase()).contains(markers[1].toLowerCase());
        assertThat(text).doesNotContain(markers[0]);
        assertThat(text).doesNotContain("??guides").doesNotContain("??seo.guides");
        assertThat(text).as("%s raw markdown syntax must not leak into rendered text", slug)
                .doesNotContain("**")
                .doesNotContain("`");
    }

    @ParameterizedTest(name = "[{index}] /guides/{0} → 301 {1}")
    @MethodSource("consolidatedRedirects")
    @DisplayName("통합된 옛 7편 슬러그(ko/en 모두)는 대상 경로로 HTTP 301 영구 리다이렉트된다 (ADR common/seo/0017)")
    void consolidatedSlugsReturn301Redirect(String oldSlug, String expectedTarget) throws Exception {
        mockMvc.perform(get("/guides/" + oldSlug))
                .andExpect(status().isMovedPermanently())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("Location", expectedTarget));

        mockMvc.perform(get("/guides/" + oldSlug).param("lang", "en"))
                .andExpect(status().isMovedPermanently())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("Location", expectedTarget));
    }

    @Test
    @DisplayName("기사 ② 비교표 — .guides-table 이 헤더 5기준과 함께 렌더된다 (기사별 특수 블록 가드)")
    void methodsComparedRendersComparisonTable() throws Exception {
        MvcResult result = mockMvc.perform(get("/guides/scheduling-methods-compared"))
                .andExpect(status().isOk())
                .andReturn();

        String html = result.getResponse().getContentAsString();
        assertThat(html).contains("class=\"guides-table\"");
        String text = visibleText(html);
        assertThat(text).contains("준비 비용").contains("응답 부담").contains("익명성");
    }

    @Test
    @DisplayName("허브 /guides — 200 + 전 기사 링크 + 카드에 summary 와 게시일·수정일(2026-11-28) 노출")
    void hubListsAllArticles() throws Exception {
        MvcResult result = mockMvc.perform(get("/guides"))
                .andExpect(status().isOk())
                .andExpect(view().name("guides/index"))
                .andReturn();

        String html = result.getResponse().getContentAsString();
        String body = visibleTextWithHrefs(html);
        for (String slug : GuideSlugs.slugs()) {
            assertThat(body).contains("/guides/" + slug);
        }
        // 카드가 제목만이 아니라 summary 본문과 게시일·수정일까지 렌더하는지 (thin 허브 방지)
        assertThat(body).contains("감이 아니라 설계로");
        String text = visibleText(html);
        assertThat(text).contains("게시 2026년 9월 19일").contains("수정 2026년 11월 28일");
    }

    @Test
    @DisplayName("허브 /guides?lang=en — 영어 렌더링 + 수정일 표기 + noindex + no hreflang")
    void hubEnglish() throws Exception {
        MvcResult result = mockMvc.perform(get("/guides").param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn();
        String html = result.getResponse().getContentAsString();
        assertThat(html).contains("lang=\"en\"");
        assertThat(html).contains("<meta name=\"robots\" content=\"noindex, follow\">");
        assertThat(html).doesNotContain("hreflang=\"en\"");
        String text = visibleText(html);
        assertThat(text).contains("Published Sep 19, 2026").contains("Updated Nov 28, 2026");
    }

    @Test
    @DisplayName("알 수 없는 guides 슬러그 → HTTP 404 + error/4xx (ADR datedate/domain/0008)")
    void unknownSlug404() throws Exception {
        mockMvc.perform(get("/guides/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("error/4xx"));
    }

    @Test
    @DisplayName("홈 푸터가 모든 guides 기사 링크를 노출한다 (GuideNavAdvice + 공용 footer)")
    void footerListsAllGuideArticles() throws Exception {
        MvcResult result = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn();

        String html = result.getResponse().getContentAsString();
        for (String slug : GuideSlugs.slugs()) {
            assertThat(html).contains("/guides/" + slug);
        }
    }

    @ParameterizedTest(name = "[{index}] /guides/{0} breadcrumb")
    @MethodSource("slugs")
    @DisplayName("기사는 허브(/guides)로 가는 가시 breadcrumb 를 양 로케일로 렌더한다 (ADR common/seo/0012)")
    void articleBreadcrumbLinksHub(String slug) throws Exception {
        String ko = mockMvc.perform(get("/guides/" + slug))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(breadcrumbNav(ko)).as("%s ko", slug)
                .contains("href=\"/guides\"")
                .contains("href=\"/\"");

        String en = mockMvc.perform(get("/guides/" + slug).param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(breadcrumbNav(en)).as("%s en", slug)
                .contains("href=\"/guides?lang=en\"")
                .contains("href=\"/?lang=en\"");
    }

    @Test
    @DisplayName("기사 바이라인은 실제 첫 공개일과 2026-11-28 개편 수정일을 보여주고 저자는 'DateDate' 다")
    void bylineShowsActualPublishDate() throws Exception {
        String ko = visibleText(mockMvc.perform(get("/guides/how-to-pick-a-date"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(ko).contains("2026년 9월 19일").contains("2026년 11월 28일")
                .doesNotContain("2026년 8월 23일").doesNotContain("DateDate 팀");

        String koNew = visibleText(mockMvc.perform(get("/guides/wedding-invitation-gathering"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(koNew).contains("2026년 10월 4일").contains("2026년 11월 28일")
                .doesNotContain("2026년 9월 24일");
    }

    @Test
    @DisplayName("가이드 기사 본문이 실제 기능(기본 7주 달력)과 일치하고 스냅샷 수치에 기준 시점을 일관 표기한다")
    void articlesMatchActualBehaviorAndDateQualifySnapshots() throws Exception {
        String koPick = visibleText(mockMvc.perform(get("/guides/how-to-pick-a-date"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(koPick)
                .doesNotContain("7주 확장 달력 모드를 켜서")
                .contains("2026년 11월 기준");

        String enPick = visibleText(mockMvc.perform(get("/guides/how-to-pick-a-date").param("lang", "en"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(enPick)
                .doesNotContain("switch on DateDate's 7-week")
                .contains("November 2026");

        String koWedding = visibleText(mockMvc.perform(get("/guides/wedding-invitation-gathering"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(koWedding).contains("2026년 11월 기준");

        String enWedding = visibleText(mockMvc.perform(get("/guides/wedding-invitation-gathering").param("lang", "en"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(enWedding).contains("November 2026");

        String enCompare = visibleText(mockMvc.perform(get("/guides/calendar-vs-poll-comparison").param("lang", "en"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(enCompare)
                .doesNotContain("2,877 live schedules")
                .contains("as of November 2026");
    }

    /** 가시 breadcrumb {@code <nav class="breadcrumb">} 블록. 없으면 빈 문자열. */
    private static String breadcrumbNav(String html) {
        Matcher m = Pattern
                .compile("(?s)<nav class=\"breadcrumb\".*?</nav>").matcher(html);
        return m.find() ? m.group() : "";
    }

    /** body 에서 script/style 블록과 태그를 제거한 가시 텍스트. */
    private static String visibleText(String html) {
        String body = extractBody(html);
        return body.replaceAll("(?s)<script.*?</script>", " ")
                .replaceAll("(?s)<style.*?</style>", " ")
                .replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    /** 링크 href 는 남기고 태그만 벗긴 본문 (허브의 기사 링크 검증용). */
    private static String visibleTextWithHrefs(String html) {
        String body = extractBody(html);
        return body.replaceAll("(?s)<script.*?</script>", " ");
    }

    private static String extractBody(String html) {
        int start = html.indexOf("<body");
        int end = html.indexOf("</body>");
        if (start < 0 || end < 0) {
            return html;
        }
        return html.substring(start, end);
    }
}
