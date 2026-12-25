package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import me.singingsandhill.calendar.datedate.application.service.ScheduleService;
import me.singingsandhill.calendar.datedate.domain.schedule.Schedule;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.entity.MenuJpaEntity;
import me.singingsandhill.calendar.datedate.infrastructure.persistence.entity.ScheduleJpaEntity;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ScheduleMenuRenderingTest {

    private static final String OWNER_ID = "menu-sec-owner";
    private static final String PAGE = "/" + OWNER_ID + "/2026/12";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private EntityManager entityManager;

    private Schedule givenSchedule() {
        Schedule schedule = scheduleService.createSchedule(OWNER_ID, 2026, 12, null);
        entityManager.flush();
        entityManager.clear();
        return schedule;
    }

    @Test
    @DisplayName("POST /api/schedules/{id}/menus 는 비http(s) URL 을 400 으로 거부하고 로케일 검증 문구를 반환한다")
    void addMenu_rejectsUnsafeScheme_withLocalizedMessage() throws Exception {
        Schedule schedule = givenSchedule();

        mockMvc.perform(post("/api/schedules/" + schedule.getId() + "/menus")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Accept-Language", "ko")
                        .content("{\"name\": \"곱창\", \"url\": \"javascript:alert(1)\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("http://")));

        mockMvc.perform(post("/api/schedules/" + schedule.getId() + "/menus")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Accept-Language", "en")
                        .content("{\"name\": \"곱창\", \"url\": \"data:text/html,hi\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("http://")));
    }

    @Test
    @DisplayName("정상 https 메뉴 URL 은 201 저장 후 일정 화면에서 rel='nofollow ugc noopener noreferrer' 로 렌더된다")
    void addMenu_validHttpsUrl_rendersWithNofollowUgc() throws Exception {
        Schedule schedule = givenSchedule();
        String url = "https://map.naver.com/p/search/강남맛집";

        mockMvc.perform(post("/api/schedules/" + schedule.getId() + "/menus")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"강남곱창\", \"url\": \"" + url + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value(url));

        entityManager.flush();
        entityManager.clear();

        String html = mockMvc.perform(get(PAGE))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("href=\"" + url + "\"")
                .contains("rel=\"nofollow ugc noopener noreferrer\"");
    }

    @Test
    @DisplayName("기존 DB 에 비표준 스킴 URL 이 남아 있어도 일정 페이지는 200 으로 열리고 링크를 출력하지 않는다")
    void legacyUnsafeMenuUrlInDb_doesNotRenderHref() throws Exception {
        Schedule schedule = givenSchedule();
        ScheduleJpaEntity scheduleEntity = entityManager.find(ScheduleJpaEntity.class, schedule.getId());
        entityManager.persist(new MenuJpaEntity(scheduleEntity, "레거시메뉴", "javascript:alert(1)", LocalDateTime.now()));
        entityManager.flush();
        entityManager.clear();

        String html = mockMvc.perform(get(PAGE))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("레거시메뉴")
                .doesNotContain("javascript:alert(1)");
    }

    @Test
    @DisplayName("홈·인사이트·일정 템플릿과 voting.js 의 모든 메뉴 외부 링크는 nofollow ugc 와 http(s) 가드를 갖춘다")
    void allMenuExternalLinkSitesIncludeNofollowUgcAndSchemeGuard() throws Exception {
        String indexHtml = readClasspath("templates/index.html");
        String trendsHtml = readClasspath("templates/insights/trends.html");
        String scheduleViewHtml = readClasspath("templates/schedule/view.html");
        String votingJs = readClasspath("static/js/schedule/voting.js");

        assertThat(indexHtml).as("index.html menu link")
                .contains("th:href=\"${menu.safeUrl()}\"")
                .contains("rel=\"nofollow ugc noopener noreferrer\"");
        assertThat(trendsHtml).as("insights/trends.html menu link")
                .contains("th:href=\"${menu.safeUrl()}\"")
                .contains("rel=\"nofollow ugc noopener noreferrer\"");
        assertThat(scheduleViewHtml).as("schedule/view.html menu link")
                .contains("th:href=\"${menu.url()}\"")
                .contains("rel=\"nofollow ugc noopener noreferrer\"");
        assertThat(votingJs).as("voting.js dynamic menu link")
                .contains("rel=\"nofollow ugc noopener noreferrer\"")
                .containsPattern("https\\?:\\\\/\\\\/");
    }

    private static String readClasspath(String path) throws Exception {
        return new String(new ClassPathResource(path).getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }
}
