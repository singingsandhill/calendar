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
import org.springframework.test.web.servlet.MvcResult;

/**
 * 법적 페이지 (privacy/terms) 로케일 렌더링 가드.
 *
 * <p>sitemap + hreflang 이 /privacy?lang=en, /terms?lang=en 을 영문 대체 페이지로
 * 광고하므로, 실제 본문도 영어로 렌더링되어야 한다. head 의 SEO 메타는 원래부터
 * 영어였으므로 (seo.privacy.* 키) 반드시 &lt;body&gt; 본문을 검증해야 한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PolicyPagesLocaleRenderingTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("GET /privacy?lang=en → 본문이 영어, html lang=en")
    void privacyEnglishBody() throws Exception {
        MvcResult result = mockMvc.perform(get("/privacy").param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn();

        String html = result.getResponse().getContentAsString();
        assertThat(html).contains("lang=\"en\"");
        String body = extractBody(html);
        assertThat(body).contains("Information We Collect");
        assertThat(body).doesNotContain("수집하는 정보");
    }

    @Test
    @DisplayName("GET /privacy (기본 ko) → 본문이 한국어, html lang=ko")
    void privacyKoreanBody() throws Exception {
        MvcResult result = mockMvc.perform(get("/privacy"))
                .andExpect(status().isOk())
                .andReturn();

        String html = result.getResponse().getContentAsString();
        assertThat(html).contains("lang=\"ko\"");
        String body = extractBody(html);
        assertThat(body).contains("수집하는 정보");
        assertThat(body).doesNotContain("Information We Collect");
    }

    @Test
    @DisplayName("/privacy — 카카오 로그인 저장 항목·활동 기록·공유 링크·세션/언어 쿠키·삭제 요청 방법을 적는다 (About 과 일치)")
    void privacyDisclosesKakaoLoginData() throws Exception {
        String ko = visibleText(mockMvc.perform(get("/privacy").param("lang", "ko"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(ko).contains("카카오 회원번호").contains("닉네임").contains("프로필 이미지 주소")
                .contains("로그인 중 활동 기록").contains("리캡 공유 링크").contains("자주 함께한 사람 이름")
                .contains("세션 쿠키").contains("CSRF").contains("언어 설정 쿠키").contains("lang")
                .contains("localStorage").contains("dd_owned_schedules").contains("datedate.onboarding.dismissed")
                .contains("cheongyakplanet@gmail.com").contains("연결을 끊어도")
                .contains("2026년 12월 2일");

        String en = visibleText(mockMvc.perform(get("/privacy").param("lang", "en"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(en).contains("Kakao user ID").contains("nickname").contains("profile image URL")
                .contains("Activity while signed in").contains("Recap share links").contains("people you met most often")
                .contains("Session cookie").contains("CSRF").contains("Language preference cookie").contains("lang")
                .contains("localStorage").contains("dd_owned_schedules").contains("datedate.onboarding.dismissed")
                .contains("cheongyakplanet@gmail.com").contains("Disconnecting DateDate")
                .contains("December 2, 2026");
    }

    @Test
    @DisplayName("/privacy — Google AdSense 필수 고지 3요소(제3자 공급업체·다른 웹사이트·파트너·aboutads.info 거부)를 양 로케일로 명시한다")
    void privacyDisclosesAdSenseRequiredClauses() throws Exception {
        String koHtml = mockMvc.perform(get("/privacy"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String ko = visibleText(koHtml);
        assertThat(ko)
                .contains("제3자 공급업체")
                .contains("다른 웹사이트")
                .contains("파트너")
                .contains("www.aboutads.info");
        assertThat(koHtml).contains("https://optout.aboutads.info/");

        String enHtml = mockMvc.perform(get("/privacy").param("lang", "en"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String en = visibleText(enHtml);
        assertThat(en)
                .contains("Third-party vendors")
                .contains("other websites")
                .contains("partners")
                .contains("www.aboutads.info");
        assertThat(enHtml).contains("https://optout.aboutads.info/");
    }

    @Test
    @DisplayName("GET /terms?lang=en → 본문이 영어, html lang=en")
    void termsEnglishBody() throws Exception {
        MvcResult result = mockMvc.perform(get("/terms").param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn();

        String html = result.getResponse().getContentAsString();
        assertThat(html).contains("lang=\"en\"");
        String body = extractBody(html);
        assertThat(body).contains("Service Overview");
        assertThat(body).doesNotContain("서비스 개요");
    }

    @Test
    @DisplayName("GET /terms (기본 ko) → 본문이 한국어, html lang=ko")
    void termsKoreanBody() throws Exception {
        MvcResult result = mockMvc.perform(get("/terms"))
                .andExpect(status().isOk())
                .andReturn();

        String html = result.getResponse().getContentAsString();
        assertThat(html).contains("lang=\"ko\"");
        String body = extractBody(html);
        assertThat(body).contains("서비스 개요");
        assertThat(body).doesNotContain("Service Overview");
    }

    @Test
    @DisplayName("GET /guide → 트러블슈팅 섹션이 양 로케일에서 렌더링된다")
    void guideTroubleshootingRenders() throws Exception {
        MvcResult ko = mockMvc.perform(get("/guide"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractBody(ko.getResponse().getContentAsString()))
                .contains("guide-faq-1")
                .contains("자주 겪는 문제 해결");

        MvcResult en = mockMvc.perform(get("/guide").param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractBody(en.getResponse().getContentAsString()))
                .contains("guide-faq-1")
                .contains("Troubleshooting common issues");
    }

    @Test
    @DisplayName("/terms — 운영자 이메일·선택적 카카오 로그인·연간 리캡 조항과 최신 수정일을 양 로케일로 표기한다")
    void termsDisclosesEmailAndKakaoLogin() throws Exception {
        String ko = visibleText(mockMvc.perform(get("/terms"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(ko).contains("cheongyakplanet@gmail.com")
                .contains("카카오 로그인")
                .contains("연간 리캡")
                .contains("2026년 11월 30일");

        String en = visibleText(mockMvc.perform(get("/terms").param("lang", "en"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(en).contains("cheongyakplanet@gmail.com")
                .contains("Kakao login")
                .contains("yearly recap")
                .contains("November 30, 2026");
    }

    @Test
    @DisplayName("/faq — 실사용 심화 14문항(시간 투표·설명·카카오 로그인·리캡·캘린더 연동·대규모/비공개)을 렌더하고 FAQPage JSON-LD 와 일치한다")
    void faqCoversExtendedProductQuestionsAndSyncsJsonLd() throws Exception {
        String koHtml = mockMvc.perform(get("/faq"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String koBody = extractBody(koHtml);
        for (int i = 1; i <= 14; i++) {
            assertThat(koBody).as("ko faq-page-%d", i).contains("id=\"faq-page-" + i + "\"");
        }
        assertThat(visibleText(koHtml))
                .contains("시간 투표")
                .contains("일정 설명")
                .contains("카카오 로그인")
                .contains("연간 리캡")
                .contains("ICS");
        assertThat(koHtml.split("\"@type\": \"Question\"").length - 1).isEqualTo(14);

        String enHtml = mockMvc.perform(get("/faq").param("lang", "en"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String enBody = extractBody(enHtml);
        for (int i = 1; i <= 14; i++) {
            assertThat(enBody).as("en faq-page-%d", i).contains("id=\"faq-page-" + i + "\"");
        }
        assertThat(enHtml.split("\"@type\": \"Question\"").length - 1).isEqualTo(14);
        assertThat(visibleText(koHtml)).doesNotContain("저장 버튼을 누르기 전까지는");
        assertThat(visibleText(enHtml)).doesNotContain("before hitting Save");
    }

    @Test
    @DisplayName("/guide — 2단계 안내 문구가 실제 대시보드(+ 일정 만들기) 흐름과 일치하고, 피드백 폼 링크에 에디터 파라미터가 없다")
    void guideStep2MatchesUiAndFeedbackLinksStripEditorParam() throws Exception {
        String koGuide = mockMvc.perform(get("/guide"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(visibleText(koGuide)).contains("+ 일정 만들기");
        assertThat(koGuide).doesNotContain("usp=publish-editor");

        String enGuide = mockMvc.perform(get("/guide").param("lang", "en"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(visibleText(enGuide)).contains("+ Create Schedule");
        assertThat(enGuide).doesNotContain("usp=publish-editor");
    }

    /** &lt;main&gt; 본문 텍스트만 — 푸터에도 이메일이 있어 본문 검사가 그냥 통과하지 않게 한다. */
    private static String visibleText(String html) {
        int start = html.indexOf("<main");
        int end = html.indexOf("</main>");
        String main = (start >= 0 && end > start) ? html.substring(start, end) : extractBody(html);
        return org.springframework.web.util.HtmlUtils.htmlUnescape(
                main.replaceAll("(?s)<[^>]+>", " ")).replaceAll("\\s+", " ");
    }

    private static String extractBody(String html) {
        int start = html.indexOf("<body");
        int end = html.indexOf("</body>");
        if (start < 0 || end < 0) {
            return html;
        }
        return html.substring(start, end);
    }
}
