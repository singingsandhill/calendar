package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.MessageSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.HtmlUtils;

import java.util.Locale;

import me.singingsandhill.calendar.datedate.domain.guide.GuideSlug;
import me.singingsandhill.calendar.datedate.domain.guide.GuideSlugs;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 가이드 기사의 FAQPage JSON-LD 가 화면 FAQ(q1~q3)와 같은 질문을 담는지 확인 (ADR common/seo/0022).
 * Google 은 구조화 데이터가 화면에 보이는 내용과 다르면 스팸 신호로 본다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GuideFaqStructuredDataTest {

    private static final Pattern LD_JSON =
            Pattern.compile("<script type=\"application/ld\\+json\">(.*?)</script>", Pattern.DOTALL);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MessageSource messageSource;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    @DisplayName("모든 가이드는 Article·BreadcrumbList 뒤에 FAQPage(질문 3개)를 내보내고, 질문은 화면 FAQ 와 같다")
    void everyGuideEmitsFaqPageMatchingVisibleFaq() throws Exception {
        for (GuideSlug guide : GuideSlugs.ALL) {
            String html = mockMvc.perform(get("/guides/" + guide.slug()))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            Matcher m = LD_JSON.matcher(html);
            assertThat(m.find()).as(guide.slug()).isTrue();
            JsonNode root = json.readTree(HtmlUtils.htmlUnescape(m.group(1)));

            JsonNode faq = null;
            for (JsonNode node : root) {
                if ("FAQPage".equals(node.path("@type").asText())) {
                    faq = node;
                }
            }
            assertThat(faq).as("%s FAQPage", guide.slug()).isNotNull();
            assertThat(faq.path("mainEntity").size()).as(guide.slug()).isEqualTo(3);

            for (int i = 1; i <= 3; i++) {
                String q = messageSource.getMessage(
                        "guides.article." + guide.slug() + ".faq.q" + i, null, Locale.KOREAN);
                assertThat(faq.path("mainEntity").get(i - 1).path("name").asText()).isEqualTo(q);
                assertThat(HtmlUtils.htmlUnescape(html)).as("%s visible q%d", guide.slug(), i).contains(q);
            }
        }
    }
}
