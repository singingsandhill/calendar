package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import me.singingsandhill.calendar.datedate.application.service.ScheduleService;
import me.singingsandhill.calendar.datedate.domain.schedule.Schedule;
import me.singingsandhill.calendar.datedate.domain.schedule.ScheduleRepository;

/**
 * 일정 화면 공유 개선 (docs/seo/2026-12-19-kakao-share-feasibility.md):
 * 카톡 미리보기(OG), 카카오 공유 버튼·SDK 조건부 렌더, 응답 현황·만들기 유도 자리.
 */
class SchedulePageShareTest {

    private static final String OWNER_ID = "share-test-owner";

    private static String render(MockMvc mockMvc, ScheduleService scheduleService,
                                 ScheduleRepository scheduleRepository, String description) throws Exception {
        Schedule created = scheduleService.createSchedule(OWNER_ID, 2025, 12, null);
        if (description != null) {
            Schedule schedule = scheduleRepository.findById(created.getId()).orElseThrow();
            schedule.changeDescription(description);
            scheduleRepository.save(schedule);
        }
        return mockMvc.perform(get("/" + OWNER_ID + "/2025/12"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Transactional
    @TestPropertySource(properties = "kakao.share.javascript-key=") // 로컬 .env 의 KAKAO_JAVASCRIPT_KEY 차단
    @DisplayName("카카오 JavaScript 키가 없을 때")
    class WithoutKakaoKey {

        @Autowired MockMvc mockMvc;
        @Autowired ScheduleService scheduleService;
        @Autowired ScheduleRepository scheduleRepository;

        @Test
        @DisplayName("공유 버튼·SDK 없이 링크 복사만 남고, 응답 현황·만들기 유도 자리는 숨김 상태로 렌더된다")
        void rendersWithoutKakao() throws Exception {
            String html = render(mockMvc, scheduleService, scheduleRepository, null);
            assertThat(html)
                    .doesNotContain("id=\"kakaoShareBtn\"")
                    .doesNotContain("kakao_js_sdk")
                    .contains("copy-link-btn")
                    .contains("id=\"responseSummary\"")
                    .contains("id=\"createOwnCta\"")
                    .doesNotContain("??schedule.");
        }

        @Test
        @DisplayName("카톡 미리보기: 제목에 브랜드, 설명이 없으면 참여 안내 문구")
        void ogWithoutDescription() throws Exception {
            String html = render(mockMvc, scheduleService, scheduleRepository, null);
            assertThat(html)
                    .contains("<meta property=\"og:title\" content=\"share-test-owner님의 2025년 12월 약속 날짜 투표 | DateDate\">")
                    .contains("<meta property=\"og:description\" content=\"가능한 날짜를 달력에서 골라 주세요. 로그인 없이 이름만 넣으면 참여할 수 있어요.\">");
        }

        @Test
        @DisplayName("카톡 미리보기: 일정 설명이 있으면 한 줄로 접어 80자까지 og:description 으로")
        void ogUsesScheduleDescription() throws Exception {
            String longLine = "가".repeat(100);
            String html = render(mockMvc, scheduleService, scheduleRepository, "송년회 장소 정해요\n" + longLine);
            String expected = ("송년회 장소 정해요 " + longLine).substring(0, 79) + "…";
            assertThat(html).contains("<meta property=\"og:description\" content=\"" + expected + "\">");
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Transactional
    @TestPropertySource(properties = "kakao.share.javascript-key=test-js-key")
    @DisplayName("카카오 JavaScript 키가 있을 때")
    class WithKakaoKey {

        @Autowired MockMvc mockMvc;
        @Autowired ScheduleService scheduleService;
        @Autowired ScheduleRepository scheduleRepository;

        @Test
        @DisplayName("공유 버튼(숨김 시작)과 SRI 가 붙은 SDK 를 렌더하고 키를 스크립트 데이터로 넘긴다")
        void rendersKakaoShare() throws Exception {
            String html = render(mockMvc, scheduleService, scheduleRepository, null);
            assertThat(html)
                    .contains("id=\"kakaoShareBtn\"")
                    .contains("카카오톡으로 보내기")
                    .contains("src=\"https://t1.kakaocdn.net/kakao_js_sdk/2.8.5/kakao.min.js\"")
                    .contains("integrity=\"sha384-")
                    .contains("crossorigin=\"anonymous\"")
                    .contains("kakaoJavascriptKey: \"test-js-key\"");
            // SDK 는 모듈 스크립트보다 앞 — defer 실행 순서상 main.js 에서 window.Kakao 가 준비돼 있다
            assertThat(html.indexOf("kakao_js_sdk")).isLessThan(html.indexOf("/js/schedule/main"));
        }
    }
}
