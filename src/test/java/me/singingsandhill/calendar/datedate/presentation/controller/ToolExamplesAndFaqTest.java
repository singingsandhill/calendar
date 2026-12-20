package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Set;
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
import org.springframework.web.util.HtmlUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import me.singingsandhill.calendar.datedate.domain.tool.KoreanPublicHolidays;

/**
 * 도구 3종(date-diff·d-day·split-bill) 계산 예시와 FAQ 가드 (ADR common/seo/0023).
 * 1) 화면 FAQ 문항 수 = FAQPage Question 수, 2) 예시 버튼 수, 3) 본문 예시 숫자를 도구와 같은 규칙으로 다시 계산해 대조.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ToolExamplesAndFaqTest {

    private static final String[] KO_DOW = {"월", "화", "수", "목", "금", "토", "일"};

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper json = new ObjectMapper();

    @ParameterizedTest(name = "{0} {1} — FAQ {2}문항이 화면과 FAQPage 에 같고, 예시 버튼 {3}개")
    @CsvSource({
            "date-diff, ko, 5, 3", "date-diff, en, 5, 3",
            "d-day, ko, 6, 3", "d-day, en, 6, 3",
            "split-bill, ko, 6, 2", "split-bill, en, 6, 2"
    })
    void faqMatchesStructuredDataAndExamplesRender(String slug, String lang, int faqCount, int exampleCount) throws Exception {
        String html = render(slug, lang);

        assertThat(count(html, "class=\"faq-item\"")).isEqualTo(faqCount);
        assertThat(count(html, "class=\"btn btn-outline btn-sm tool-example-btn\"")).isEqualTo(exampleCount);
        assertThat(html).doesNotContain("??tool.");

        JsonNode faqPage = null;
        Matcher m = Pattern.compile("(?s)<script type=\"application/ld\\+json\">(.*?)</script>").matcher(html);
        while (m.find()) {
            JsonNode root = json.readTree(m.group(1));   // 유효 JSON 이어야 한다
            for (JsonNode node : root.isArray() ? root : json.createArrayNode().add(root)) {
                if ("FAQPage".equals(node.path("@type").asText())) {
                    faqPage = node;
                }
            }
        }
        assertThat(faqPage).as("FAQPage JSON-LD").isNotNull();
        assertThat(faqPage.path("mainEntity")).hasSize(faqCount);
        String visible = visibleText(html);
        for (JsonNode q : faqPage.path("mainEntity")) {
            assertThat(visible).contains(q.path("name").asText());
        }
    }

    @Test
    @DisplayName("날짜 계산기 예시 — 일수·평일·공휴일 제외 값이 계산기 규칙(종료일 미포함, KoreanPublicHolidays)과 같다")
    void dateDiffExampleNumbers() throws Exception {
        String text = visibleText(render("date-diff", "ko"));

        LocalDate s1 = LocalDate.of(2027, 1, 4), e1 = LocalDate.of(2027, 4, 1);
        long d1 = ChronoUnit.DAYS.between(s1, e1);
        assertThat(text).contains("%s ~ %s은 %d일(%d주, 약 %d개월)".formatted(ko(s1), ko(e1), d1, d1 / 7, Math.round(d1 / 30.44)))
                .contains("평일만 세면 %d일, 공휴일까지 빼면 %d일".formatted(workdays(s1, e1, false), workdays(s1, e1, true)));

        LocalDate s2 = LocalDate.of(2026, 12, 24), e2 = LocalDate.of(2027, 12, 24);
        long d2 = ChronoUnit.DAYS.between(s2, e2);
        int w2 = workdays(s2, e2, false), h2 = workdays(s2, e2, true);
        assertThat(text).contains("%s ~ %s는 %d일(%d주, %d개월)".formatted(ko(s2), ko(e2), d2, d2 / 7, Math.round(d2 / 30.44)))
                .contains("평일만 세면 %d일, 공휴일까지 빼면 %d일".formatted(w2, h2))
                .contains("모두 %d일이 빠집니다".formatted(w2 - h2));

        LocalDate s3 = LocalDate.of(2027, 9, 1), e3 = LocalDate.of(2027, 10, 1);
        assertThat(text).contains("%s ~ %s은 %d일".formatted(ko(s3), ko(e3), ChronoUnit.DAYS.between(s3, e3)))
                .contains("평일 %d일 중".formatted(workdays(s3, e3, false)))
                .contains("실제 업무일은 %d일".formatted(workdays(s3, e3, true)));
    }

    @Test
    @DisplayName("D-Day 예시 — 1일 포함 기념일·N일 전·준비 역산 날짜가 계산기 규칙과 같다")
    void dDayExampleNumbers() throws Exception {
        String text = visibleText(render("d-day", "ko"));

        LocalDate start = LocalDate.of(2026, 12, 25);
        assertThat(text).contains("100일은 " + ko(start.plusDays(99)))
                .contains("200일은 " + ko(start.plusDays(199)))
                .contains("1,000일은 " + ko(start.plusDays(999)))
                .contains("1주년은 " + ko(start.plusYears(1)));

        LocalDate exam = LocalDate.of(2027, 11, 18);
        assertThat(text).contains(ko(exam.minusDays(100)) + "이 D-100");

        LocalDate party = LocalDate.of(2027, 12, 17);
        for (int offset : new int[] {28, 21, 14, 3, 1}) {
            LocalDate d = party.minusDays(offset);
            assertThat(text).contains("D-%d %d월 %d일(%s)".formatted(offset, d.getMonthValue(), d.getDayOfMonth(), dow(d)));
        }

        LocalDate baby = LocalDate.of(2027, 6, 5);
        LocalDate b100 = baby.plusDays(99);
        assertThat(text).contains("백일은 %d년 %d월 %d일(%s)".formatted(b100.getYear(), b100.getMonthValue(), b100.getDayOfMonth(), dow(b100)));
    }

    @Test
    @DisplayName("정산기 예시 — 차수별 균등 분할 후 사람별 합계 100원 올림 결과와 같다")
    void splitBillExampleNumbers() throws Exception {
        String text = visibleText(render("split-bill", "ko"));

        // 예시 1: 312,000원 6명 + 87,500원 4명
        long stay = ceil100(312000.0 / 6 + 87500.0 / 4);
        long leave = ceil100(312000.0 / 6);
        assertThat(text).contains("%s원이라 %s원".formatted(won((long) (312000.0 / 6 + 87500.0 / 4)), won(stay)))
                .contains("1차만 간 2명은 %s원".formatted(won(leave)))
                .contains("걷는 돈은 %s원".formatted(won(stay * 4 + leave * 2)))
                .contains("%s원보다 %d원 많습니다".formatted(won(312000 + 87500), stay * 4 + leave * 2 - 399500));

        // 예시 2: 식사 180,000원 5명 + 주류 64,000원 3명
        long sober = ceil100(180000.0 / 5);
        long drank = ceil100(180000.0 / 5 + 64000.0 / 3);
        assertThat(text).contains("마시지 않은 2명은 %s원".formatted(won(sober)))
                .contains("%s원이라 %s원".formatted(won((long) (180000.0 / 5 + 64000.0 / 3)), won(drank)))
                .contains("남는 돈은 %d원".formatted(sober * 2 + drank * 3 - 244000));
    }

    private String render(String slug, String lang) throws Exception {
        return mockMvc.perform(get("/tools/" + slug).param("lang", lang))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static int workdays(LocalDate start, LocalDate endExclusive, boolean excludeHolidays) {
        Set<LocalDate> holidays = new HashSet<>(KoreanPublicHolidays.all());
        int n = 0;
        for (LocalDate d = start; d.isBefore(endExclusive); d = d.plusDays(1)) {
            boolean weekend = d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
            if (!weekend && !(excludeHolidays && holidays.contains(d))) {
                n++;
            }
        }
        return n;
    }

    private static long ceil100(double raw) {
        return (long) Math.ceil(raw / 100) * 100;
    }

    private static String won(long amount) {
        return "%,d".formatted(amount);
    }

    private static String dow(LocalDate d) {
        return KO_DOW[d.getDayOfWeek().getValue() - 1];
    }

    private static String ko(LocalDate d) {
        return d + "(" + dow(d) + ")";
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + needle.length())) {
            n++;
        }
        return n;
    }

    private static String visibleText(String html) {
        int start = html.indexOf("<body");
        int end = html.indexOf("</body>");
        String body = (start >= 0 && end > start) ? html.substring(start, end) : html;
        body = body.replaceAll("(?is)<(script|style|noscript)[^>]*>.*?</\\1>", " ");
        return HtmlUtils.htmlUnescape(body.replaceAll("(?s)<[^>]+>", " ")).replaceAll("\\s+", " ");
    }
}
