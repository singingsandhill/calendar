package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import me.singingsandhill.calendar.datedate.domain.owner.Owner;
import me.singingsandhill.calendar.datedate.domain.owner.OwnerRepository;
import me.singingsandhill.calendar.datedate.domain.schedule.Schedule;
import me.singingsandhill.calendar.datedate.domain.schedule.ScheduleRepository;

/**
 * 도구(일정 페이지·대시보드) → 색인 콘텐츠/도구 자연 내부 동선 가드 (Phase 3-B, ADR datedate/ux/0007).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ToolToContentLinkingTest {

    private static final String OWNER_ID = "ctx-link-owner";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OwnerRepository ownerRepository;

    @Autowired
    private ScheduleRepository scheduleRepository;

    @BeforeEach
    void setUp() {
        ownerRepository.save(new Owner(OWNER_ID));
        scheduleRepository.save(new Schedule(OWNER_ID, 2026, 11));
    }

    @Test
    @DisplayName("일정 페이지(/owner/2026/11) 하단에 더치페이 정산기·날짜 계산기·가이드 맥락 링크가 로케일별로 노출된다")
    void scheduleViewRendersContextualContentLinks() throws Exception {
        String ko = mockMvc.perform(get("/" + OWNER_ID + "/2026/11"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String koMain = extractMain(ko);
        assertThat(koMain).contains("class=\"tool-context-links\"");
        assertThat(koMain).contains("href=\"/tools/split-bill\"");
        assertThat(koMain).contains("href=\"/tools/date-diff\"");
        assertThat(koMain).contains("href=\"/guides/how-to-pick-a-date\"");
        assertThat(koMain).doesNotContain("영업일·D-Day 날짜 계산기");

        String en = mockMvc.perform(get("/" + OWNER_ID + "/2026/11").param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String enMain = extractMain(en);
        assertThat(enMain).contains("class=\"tool-context-links\"");
        assertThat(enMain).contains("href=\"/tools/split-bill?lang=en\"");
        assertThat(enMain).contains("href=\"/tools/date-diff?lang=en\"");
        assertThat(enMain).contains("href=\"/guides/how-to-pick-a-date?lang=en\"");
        assertThat(enMain).contains("rel=\"nofollow\"");
    }

    @Test
    @DisplayName("일정이 있는 오너 대시보드(/owner) 하단에 가이드·인사이트·모임 도구 맥락 링크가 로케일별로 노출된다")
    void ownerDashboardRendersContextualContentLinks() throws Exception {
        String ko = mockMvc.perform(get("/" + OWNER_ID))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String koMain = extractMain(ko);
        assertThat(koMain).contains("class=\"tool-context-links\"");
        assertThat(koMain).contains("href=\"/guides/how-to-pick-a-date\"");
        assertThat(koMain).contains("href=\"/insights/trends\"");
        assertThat(koMain).contains("href=\"/tools\"");

        String en = mockMvc.perform(get("/" + OWNER_ID).param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String enMain = extractMain(en);
        assertThat(enMain).contains("class=\"tool-context-links\"");
        assertThat(enMain).contains("href=\"/guides/how-to-pick-a-date?lang=en\"");
        assertThat(enMain).contains("href=\"/insights/trends?lang=en\"");
        assertThat(enMain).contains("href=\"/tools?lang=en\"");
        assertThat(enMain).contains("rel=\"nofollow\"");
    }

    private static String extractMain(String html) {
        int start = html.indexOf("<main");
        int end = html.indexOf("</main>");
        return (start >= 0 && end > start) ? html.substring(start, end) : html;
    }
}
