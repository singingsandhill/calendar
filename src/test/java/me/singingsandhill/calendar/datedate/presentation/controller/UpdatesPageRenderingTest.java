package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import me.singingsandhill.calendar.datedate.domain.owner.ReservedOwnerIds;
import me.singingsandhill.calendar.datedate.domain.release.ReleaseNote;
import me.singingsandhill.calendar.datedate.domain.release.ReleaseNotes;

/** /updates 업데이트 소식 페이지 회귀 가드 (ADR common/seo/0022). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UpdatesPageRenderingTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("GET /updates (ko) — 200, 모든 소식 제목·항목이 메시지 누락 없이 렌더되고 index, follow 다")
    void koreanPageRendersEveryNote() throws Exception {
        String html = mockMvc.perform(get("/updates"))
                .andExpect(status().isOk())
                .andExpect(view().name("updates"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("lang=\"ko\"")
                .contains("<h1>업데이트 소식</h1>")
                .contains("최종 업데이트: " + ReleaseNotes.latestDate().format(java.time.format.DateTimeFormatter.ofPattern("yyyy년 M월 d일")))
                .contains("\"@type\": \"WebPage\"")
                .contains("\"dateModified\": \"" + ReleaseNotes.latestDate() + "\"")
                .contains("<meta name=\"robots\" content=\"index, follow\"")
                .doesNotContain("??updates.");
        for (ReleaseNote note : ReleaseNotes.ALL) {
            assertThat(html).as(note.key())
                    .contains("id=\"" + note.key() + "\"")
                    .contains("datetime=\"" + note.date() + "\"");
        }
    }

    @Test
    @DisplayName("GET /updates?lang=en — 영문 렌더, 한국어 단독 색인 정책으로 noindex, follow")
    void englishPageRendersAndIsNoindex() throws Exception {
        String html = mockMvc.perform(get("/updates").param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("lang=\"en\"")
                .contains("What&#39;s New")
                .contains(ReleaseNotes.latestDate().format(java.time.format.DateTimeFormatter.ofPattern("MMMM d, yyyy", java.util.Locale.ENGLISH)))
                .contains("<meta name=\"robots\" content=\"noindex, follow\"")
                .doesNotContain("??updates.");
    }

    @Test
    @DisplayName("푸터에서 /updates 로 연결되고, updates 는 오너 ID 로 점유되지 않는다")
    void footerLinksAndReserved() throws Exception {
        String home = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(home).contains("href=\"/updates\"");
        assertThat(ReservedOwnerIds.isReserved("updates")).isTrue();
    }
}
