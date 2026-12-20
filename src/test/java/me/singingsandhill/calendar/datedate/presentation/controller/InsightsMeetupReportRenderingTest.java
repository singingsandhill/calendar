package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.HtmlUtils;

import me.singingsandhill.calendar.datedate.application.dto.MeetupReportDto;
import me.singingsandhill.calendar.datedate.application.dto.MeetupReportDto.LeadTimeBlock;
import me.singingsandhill.calendar.datedate.application.dto.MeetupReportDto.ConsensusBlock;
import me.singingsandhill.calendar.datedate.application.dto.MeetupReportDto.MonthCount;
import me.singingsandhill.calendar.datedate.application.dto.MeetupReportDto.MonthlyBlock;
import me.singingsandhill.calendar.datedate.application.dto.MeetupReportDto.Share;
import me.singingsandhill.calendar.datedate.application.dto.MeetupReportDto.WeekdayBlock;
import me.singingsandhill.calendar.datedate.application.dto.PopularItemDto;
import me.singingsandhill.calendar.datedate.application.dto.ServiceStatsDto;
import me.singingsandhill.calendar.datedate.application.service.InsightsService;
import me.singingsandhill.calendar.datedate.application.service.PopularityService;

/** /insights/trends 모임 데이터 섹션 및 로케일별 인기 순위 가드 (ADR datedate/domain/0013, 0014). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InsightsMeetupReportRenderingTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InsightsService insightsService;

    @MockitoBean
    private PopularityService popularityService;

    private static final MeetupReportDto FULL = new MeetupReportDto(LocalDate.of(2026, 10, 14),
            new WeekdayBlock(18240, List.of(new Share("SUNDAY", 20), new Share("MONDAY", 0), new Share("TUESDAY", 0),
                    new Share("WEDNESDAY", 0), new Share("THURSDAY", 20), new Share("FRIDAY", 20), new Share("SATURDAY", 40))),
            new MonthlyBlock(30, List.of(new MonthCount(2026, 9, 10, 50, false), new MonthCount(2026, 10, 20, 100, true))),
            new LeadTimeBlock(30, 9, List.of(new Share("D0_6", 34), new Share("D7_13", 33),
                    new Share("D14_27", 20), new Share("D28_PLUS", 13))),
            new ConsensusBlock(1135, 5, List.of(new Share("ALL", 61), new Share("MISSING_ONE", 27),
                    new Share("MISSING_TWO_PLUS", 12))));

    /** 라이브(2026-12-20)처럼 요일 차이가 1%p 뿐인 블록. */
    private static final WeekdayBlock FLAT_WEEKDAYS = new WeekdayBlock(64659, List.of(new Share("SUNDAY", 14),
            new Share("MONDAY", 14), new Share("TUESDAY", 14), new Share("WEDNESDAY", 14), new Share("THURSDAY", 14),
            new Share("FRIDAY", 15), new Share("SATURDAY", 15)));

    @BeforeEach
    void stats() {
        when(insightsService.getServiceStats()).thenReturn(new ServiceStatsDto(0, 0, 0, 0, 0, 0, 0, 0, 0));
        when(popularityService.getPopularLocations(org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of());
        when(popularityService.getPopularMenus(org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of());
    }

    @Test
    @DisplayName("ko — 세 블록과 기준일·정의가 그려진다")
    void koreanBlocks() throws Exception {
        when(insightsService.getMeetupReport(any())).thenReturn(FULL);
        String text = visibleText(render("ko"));
        assertThat(text).contains("기준: 2026-10-14").contains("요일별 가능 비율").contains("날짜 18,240개").contains("토요일 40%")
                .contains("월별 일정 수").contains("2026년 10월").contains("진행 중")
                .contains("미리 잡는 기간").contains("중앙값 9일").contains("6일 이내 34%");
    }

    @Test
    @DisplayName("en — 영어로 그려진다")
    void englishBlocks() throws Exception {
        when(insightsService.getMeetupReport(any())).thenReturn(FULL);
        String text = visibleText(render("en"));
        assertThat(text).contains("As of 2026-10-14").contains("Availability by day of week").contains("Saturday 40%")
                .contains("Schedules per month").contains("in progress").contains("Median 9 days");
    }

    @Test
    @DisplayName("en — 한글 UGC 인기 장소·메뉴 블록은 숨기고 모임 데이터 리포트만 보여준다 (ADR datedate/domain/0014)")
    void englishHidesKoreanUgcPopularRankings() throws Exception {
        when(insightsService.getMeetupReport(any())).thenReturn(FULL);
        when(popularityService.getPopularLocations(org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of(
                new PopularItemDto("강남", null, 17, java.time.LocalDateTime.of(2026, 10, 1, 12, 0))));
        when(popularityService.getPopularMenus(org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of(
                new PopularItemDto("곱창", null, 7, java.time.LocalDateTime.of(2026, 10, 1, 12, 0))));

        String koText = visibleText(render("ko"));
        assertThat(koText).contains("인기 순위").contains("강남").contains("곱창");

        String enText = visibleText(render("en"));
        assertThat(enText)
                .contains("Availability by day of week")
                .doesNotContain("강남")
                .doesNotContain("곱창")
                .doesNotContain("Popular Rankings")
                .doesNotContain("Top 10 Locations");
    }

    @Test
    @DisplayName("en — 중앙값 1일은 단수(1 day)")
    void englishMedianSingular() throws Exception {
        when(insightsService.getMeetupReport(any())).thenReturn(new MeetupReportDto(LocalDate.of(2026, 10, 14), null, null,
                new LeadTimeBlock(30, 1, List.of(new Share("D0_6", 100), new Share("D7_13", 0),
                        new Share("D14_27", 0), new Share("D28_PLUS", 0))), null));
        assertThat(visibleText(render("en"))).contains("Median 1 day").doesNotContain("Median 1 days");
        assertThat(visibleText(render("ko"))).contains("중앙값 1일");
    }

    @Test
    @DisplayName("블록이 모두 null 이면 모임 데이터 섹션이 없다")
    void hiddenWhenNoBlocks() throws Exception {
        when(insightsService.getMeetupReport(any())).thenReturn(new MeetupReportDto(LocalDate.of(2026, 10, 14), null, null, null, null));
        String text = visibleText(render("ko"));
        assertThat(text).doesNotContain("요일별 가능 비율").doesNotContain("기준: 2026-10-14");
    }

    @Test
    @DisplayName("합의 블록 — 제목·표본·중앙값·세 구간이 ko/en 으로 그려진다 (ADR datedate/domain/0016)")
    void consensusBlock() throws Exception {
        when(insightsService.getMeetupReport(any())).thenReturn(FULL);
        assertThat(visibleText(render("ko"))).contains("모두 되는 날이 있었을까").contains("일정 1,135개")
                .contains("가능 날짜 중앙값 5일").contains("전원 가능한 날 있음 61%").contains("1명 빠지는 날이 최선 27%")
                .contains("2명 이상 빠짐 12%");
        assertThat(visibleText(render("en"))).contains("Was there a day that worked for everyone?")
                .contains("Median dates picked per participant: 5").contains("A day worked for everyone 61%");
    }

    @Test
    @DisplayName("요일 차이 3%p 이하 — 7개 막대 대신 한 문장 요약 (ADR datedate/domain/0016)")
    void flatWeekdaysRenderAsSentence() throws Exception {
        when(insightsService.getMeetupReport(any())).thenReturn(new MeetupReportDto(LocalDate.of(2026, 12, 20),
                FLAT_WEEKDAYS, null, null, null));
        String ko = visibleText(render("ko"));
        assertThat(ko).contains("요일별 가능 비율").contains("날짜 64,659개").contains("모두 14~15%로 거의 같습니다")
                .doesNotContain("일요일 14%").doesNotContain("토요일 15%");
        String en = visibleText(render("en"));
        assertThat(en).contains("gets 14–15%").doesNotContain("Saturday 15%");
    }

    private String render(String lang) throws Exception {
        return mockMvc.perform(get("/insights/trends").param("lang", lang))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static String visibleText(String html) {
        int start = html.indexOf("<body");
        int end = html.indexOf("</body>");
        String body = (start >= 0 && end > start) ? html.substring(start, end) : html;
        body = body.replaceAll("(?is)<(script|style|noscript)[^>]*>.*?</\\1>", " ");
        return HtmlUtils.htmlUnescape(body.replaceAll("(?s)<[^>]+>", " ")).replaceAll("\\s+", " ");
    }
}
