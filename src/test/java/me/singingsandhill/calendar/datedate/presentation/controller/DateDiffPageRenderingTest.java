package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * /tools/date-diff 실용 기능(2025~2027 한국 공휴일 제외 영업일·D-Day·프리셋) 및 SERP/내부링크 가드 (Phase 3-A).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DateDiffPageRenderingTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("GET /tools/date-diff (ko) — 한국 공휴일 제외 체크박스·D-Day 배지·2025~2027 공휴일 데이터·개선된 SERP 제목을 렌더한다")
    void koreanDateDiffEnhancedFeatures() throws Exception {
        String html = mockMvc.perform(get("/tools/date-diff"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("<title>날짜 계산기 — 일수·영업일 (공휴일 제외) | DateDate</title>");
        assertThat(html).contains("id=\"excludeKrHolidays\"");
        assertThat(html).contains("id=\"diffDday\"");
        // 서버에서 주입한 2025~2027 한국 관공서 공휴일 데이터 포함
        assertThat(html).contains("2025-01-29").contains("2026-09-24").contains("2027-02-08");
        // 확장된 실전 프리셋 (30일 / 올해 남은 일수)
        assertThat(html).contains("setPreset('today', 30)");
        assertThat(html).contains("setPreset('today', 'year-end')");
        // 공휴일 FAQ 문구가 구 문구("검토 중")에서 실제 지원 안내로 갱신됨
        assertThat(html).contains("2025~2027년").doesNotContain("검토 중입니다");
        // 관련 콘텐츠 내부 링크 확장
        assertThat(html).contains("href=\"/guides/how-to-pick-a-date\"");
        assertThat(html).contains("href=\"/guides/wedding-invitation-gathering\"");
        // [start, end) 반열린 구간을 엑셀 NETWORKDAYS(양끝 포함)와 동일하다고 오기하지 않는다
        assertThat(html).doesNotContain("NETWORKDAYS</code> 함수와 동일한 셈법")
                .contains("NETWORKDAYS");
    }

    @Test
    @DisplayName("GET /tools/date-diff?lang=en — 영문 공휴일 제외 옵션·D-Day 배지·로케일 유지 관련 링크를 렌더한다")
    void englishDateDiffEnhancedFeatures() throws Exception {
        String html = mockMvc.perform(get("/tools/date-diff").param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("id=\"excludeKrHolidays\"");
        assertThat(html).contains("id=\"diffDday\"");
        assertThat(html).contains("2026-09-24");
        assertThat(html).doesNotContain("does not have a holiday calendar");
        assertThat(html).contains("href=\"/guides/how-to-pick-a-date?lang=en\"");
        assertThat(html).doesNotContain("same convention as Excel")
                .contains("NETWORKDAYS");
    }
}
