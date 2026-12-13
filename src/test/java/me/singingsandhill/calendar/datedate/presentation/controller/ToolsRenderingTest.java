package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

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
