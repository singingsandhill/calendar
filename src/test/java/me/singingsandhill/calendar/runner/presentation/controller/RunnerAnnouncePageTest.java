package me.singingsandhill.calendar.runner.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * /runners/announce 공지 이미지 생성기 — 크루 템플릿 4종(정기런 포스터 2색·상세 안내·월간 일정표) 가드.
 *
 * <p>캔버스 그리기는 static/js/announce-generator.js 가 하고, 배경 URL 은 템플릿이 렌더한
 * {@code data-bg} 에서 읽는다(콘텐츠 해시 경로라 JS 에 하드코딩하지 않는다).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RunnerAnnouncePageTest {

    private static final List<String> TEMPLATES = List.of("poster-green", "poster-purple", "detail", "calendar");

    @Autowired
    private MockMvc mockMvc;

    private String announceHtml() throws Exception {
        return mockMvc.perform(get("/runners/announce"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("GET /runners/announce → 템플릿 4종 선택지와 각 배경 이미지 경로(data-bg)를 렌더")
    void rendersFourTemplatesWithBackgrounds() throws Exception {
        String html = announceHtml();

        for (String key : TEMPLATES) {
            assertThat(html).contains("value=\"" + key + "\"");
            assertThat(html).containsPattern("data-bg=\"/image/announce/" + key + "(-[0-9a-f]{32})?\\.webp\"");
        }
        assertThat(html).contains("id=\"announceCanvas\" width=\"1080\" height=\"1350\"");
        assertThat(html).contains("/js/announce-generator");
    }

    @Test
    @DisplayName("템플릿 배경 이미지 4장이 정적 리소스에 존재")
    void backgroundImagesExist() {
        for (String key : TEMPLATES) {
            assertThat(new ClassPathResource("static/image/announce/" + key + ".webp").exists())
                    .as("static/image/announce/%s.webp", key)
                    .isTrue();
        }
    }

    @Test
    @DisplayName("캔버스 숫자·월 글꼴(Anton·Alumni Sans)은 /css/fonts/ 에 자체 호스팅되고 runners.css 가 상대 경로로 연결")
    void canvasFontsAreSelfHostedUnderCss() throws Exception {
        // runners. 서브도메인은 /css/ 등 정적 접두사만 같은 출처로 서빙한다(HostRoutingFilter).
        // 다른 경로면 메인 호스트로 301 돼 교차 출처 글꼴 로드가 막힌다.
        String css = new ClassPathResource("static/css/runners.css").getContentAsString(StandardCharsets.UTF_8);
        for (String font : List.of("anton-latin.woff2", "alumni-sans-900-latin.woff2")) {
            assertThat(new ClassPathResource("static/css/fonts/" + font).exists()).as(font).isTrue();
            assertThat(css).contains("url('fonts/" + font + "')");
        }
    }

    @Test
    @DisplayName("캔버스 글꼴 Pretendard 를 동기 stylesheet 로 불러 스크립트 실행 전에 @font-face 가 등록된다")
    void loadsPretendardAsBlockingStylesheet() throws Exception {
        // 공용 head 는 Pretendard 를 preload→onload 로 비동기 적용한다. 그 전에 캔버스가 그려지면
        // 시스템 글꼴로 찍히므로, 이 페이지만 같은 CSS 를 렌더 차단 stylesheet 로 한 번 더 건다.
        assertThat(announceHtml()).containsPattern(
                "rel=\"stylesheet\"\\s+href=\"https://cdn\\.jsdelivr\\.net/gh/orioncactus/pretendard@[^\"]+\\.css\"");
    }
}
