package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.HtmlUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import me.singingsandhill.calendar.datedate.domain.tool.KoreanPublicHolidays;

/**
 * /tools 허브 및 4종 실용 도구 렌더링·SEO·콘텐츠 밀도 가드 (ADR common/seo/0020).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ToolsRenderingTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("GET /tools 허브 — 200, 도구 4종 링크 전부 노출, KO index / EN noindex")
    void toolsHubListsAllFourTools() throws Exception {
        String ko = mockMvc.perform(get("/tools"))
                .andExpect(status().isOk())
                .andExpect(view().name("tools/index"))
                .andReturn().getResponse().getContentAsString();

        assertThat(ko)
                .contains("<meta name=\"robots\" content=\"index, follow\">")
                .contains("\"@type\": \"CollectionPage\"")
                .contains("href=\"/tools/date-diff\"")
                .contains("href=\"/tools/korean-holidays\"")
                .contains("href=\"/tools/d-day\"")
                .contains("href=\"/tools/split-bill\"")
                .doesNotContain("??tools.")
                .doesNotContain("??seo.");

        String en = mockMvc.perform(get("/tools").param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(en)
                .contains("<meta name=\"robots\" content=\"noindex, follow\">")
                .doesNotContain("??tools.");
    }

    @ParameterizedTest(name = "GET /tools/{0} → {1}")
    @CsvSource({
            "date-diff, tools/date-diff, 영업일",
            "korean-holidays, tools/korean-holidays, 제헌절",
            "d-day, tools/d-day, 시작일",
            "split-bill, tools/split-bill, 차등"
    })
    @DisplayName("개별 도구 4종 — KO 200 + 충분한 설명 본문 + /tools 3단계 브레드크럼 + 미해석 키 0건 + EN noindex")
    void individualToolsRenderRichContentAndProperRobots(String slug, String expectedView, String koMarker) throws Exception {
        String koHtml = mockMvc.perform(get("/tools/" + slug))
                .andExpect(status().isOk())
                .andExpect(view().name(expectedView))
                .andReturn().getResponse().getContentAsString();

        assertThat(koHtml)
                .contains("<meta name=\"robots\" content=\"index, follow\">")
                .contains("\"@type\": \"WebApplication\"")
                .contains("href=\"/tools\"")
                .contains(">모임 도구</a>")
                .doesNotContain("??tool.")
                .doesNotContain("??seo.");

        String koText = visibleMainText(koHtml);
        assertThat(koText).contains(koMarker);
        assertThat(koText.length())
                .as("/tools/%s KO main visible text (%d chars)", slug, koText.length())
                .isGreaterThanOrEqualTo(1_400);

        String enHtml = mockMvc.perform(get("/tools/" + slug).param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(enHtml)
                .contains("<meta name=\"robots\" content=\"noindex, follow\">")
                .doesNotContain("??tool.")
                .doesNotContain("??seo.");
    }

    @Test
    @DisplayName("/tools/korean-holidays — 2026·2027 관공서 공휴일과 2027 추석 9일 황금연휴가 서버 렌더링 HTML에 포함된다")
    void koreanHolidaysRendersSsrHolidayAndGoldenBreakTables() throws Exception {
        String html = mockMvc.perform(get("/tools/korean-holidays"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        for (String expected : List.of("2026-07-17", "제헌절", "2026-06-03", "2027-09-14", "2027-09-15", "9일")) {
            assertThat(html).contains(expected);
        }
    }

    @Test
    @DisplayName("/tools/korean-holidays — SSR 기본 활성 연도(defaultYear)가 KST 현재 연도에 맞춰 탭·패널 hidden 을 설정한다")
    void koreanHolidaysActivatesCurrentKstYearTabOnSsr() throws Exception {
        MvcResult result = mockMvc.perform(get("/tools/korean-holidays"))
                .andExpect(status().isOk())
                .andReturn();

        int rawYear = LocalDate.now(ZoneId.of("Asia/Seoul")).getYear();
        int expectedYear = Math.min(Math.max(rawYear, KoreanPublicHolidays.MIN_YEAR), KoreanPublicHolidays.MAX_YEAR);

        assertThat(result.getModelAndView()).isNotNull();
        assertThat(result.getModelAndView().getModel().get("defaultYear")).isEqualTo(expectedYear);

        String html = result.getResponse().getContentAsString();
        for (int year : List.of(2025, 2026, 2027)) {
            Matcher tab = Pattern.compile("<button[^>]*data-year=\"" + year + "\"[^>]*>").matcher(html);
            assertThat(tab.find()).as("tab button for %d", year).isTrue();
            if (year == expectedYear) {
                assertThat(tab.group()).contains("is-active").contains("aria-selected=\"true\"");
            } else {
                assertThat(tab.group()).doesNotContain("is-active").contains("aria-selected=\"false\"");
            }

            Matcher panel = Pattern.compile("<div[^>]*data-year-panel=\"" + year + "\"[^>]*>").matcher(html);
            assertThat(panel.find()).as("panel for %d", year).isTrue();
            if (year == expectedYear) {
                assertThat(panel.group()).doesNotContain("hidden");
            } else {
                assertThat(panel.group()).contains("hidden");
            }
        }
    }

    @ParameterizedTest(name = "/tools/korean-holidays ({0}) — FAQPage JSON-LD 4문항이 화면 FAQ 와 일치한다")
    @CsvSource({"ko", "en"})
    void koreanHolidaysEmitsFaqPageMatchingVisibleFourQuestions(String lang) throws Exception {
        String html = mockMvc.perform(get("/tools/korean-holidays").param("lang", lang))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        ObjectMapper json = new ObjectMapper();
        JsonNode faqPage = null;
        Matcher m = Pattern.compile("(?s)<script type=\"application/ld\\+json\">(.*?)</script>").matcher(html);
        while (m.find()) {
            JsonNode root = json.readTree(HtmlUtils.htmlUnescape(m.group(1)));
            for (JsonNode node : root.isArray() ? root : json.createArrayNode().add(root)) {
                if ("FAQPage".equals(node.path("@type").asText())) {
                    faqPage = node;
                }
            }
        }

        assertThat(faqPage).as("[%s] /tools/korean-holidays FAQPage JSON-LD", lang).isNotNull();
        assertThat(faqPage.path("mainEntity")).hasSize(4);

        String visible = HtmlUtils.htmlUnescape(visibleMainText(html));
        for (JsonNode q : faqPage.path("mainEntity")) {
            assertThat(visible).contains(q.path("name").asText());
            assertThat(visible).contains(q.path("acceptedAnswer").path("text").asText());
        }
    }

    private static String visibleMainText(String html) {
        int start = html.indexOf("<main");
        int end = html.indexOf("</main>");
        String main = (start >= 0 && end > start) ? html.substring(start, end) : html;
        return main.replaceAll("(?s)<script.*?</script>", " ")
                .replaceAll("(?s)<style.*?</style>", " ")
                .replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
