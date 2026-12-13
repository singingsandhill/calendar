package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import me.singingsandhill.calendar.datedate.domain.owner.ReservedOwnerIds;

/**
 * /contact 전용 페이지 및 브랜드 이메일(contact@datedate.site) 전환 회귀 가드 (ADR common/seo/0019).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ContactPageRenderingTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("GET /contact (ko/en) — 200, ContactPage JSON-LD, contact@datedate.site, GitHub rel=me 를 렌더한다")
    void contactPageRendersInBothLocales() throws Exception {
        String ko = mockMvc.perform(get("/contact"))
                .andExpect(status().isOk())
                .andExpect(view().name("contact"))
                .andReturn().getResponse().getContentAsString();
        assertThat(ko)
                .contains("lang=\"ko\"")
                .contains("\"@type\": \"ContactPage\"")
                .contains("mailto:contact@datedate.site")
                .contains("https://github.com/singingsandhill")
                .contains("rel=\"me noopener noreferrer\"")
                .contains("문의하기")
                .doesNotContain("??contact.");

        String en = mockMvc.perform(get("/contact").param("lang", "en"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(en)
                .contains("lang=\"en\"")
                .contains("\"@type\": \"ContactPage\"")
                .contains("mailto:contact@datedate.site")
                .contains("Contact Us")
                .doesNotContain("??contact.");
    }

    @Test
    @DisplayName("contact 는 ReservedOwnerIds 에 예약되어 오너 대시보드로 가려지지 않는다")
    void contactSlugIsReserved() {
        assertThat(ReservedOwnerIds.isReserved("contact")).isTrue();
    }

    @Test
    @DisplayName("모든 공개 핵심 페이지에 구 타서비스 이메일(cheongyakplanet) 및 401 Google Forms 링크가 0건이고 contact@datedate.site 와 /contact 가 노출된다")
    void publicPagesContainBrandEmailAndNoBrokenLegacyContactLinks() throws Exception {
        for (String path : List.of("/", "/about", "/contact", "/privacy", "/terms", "/faq", "/guide", "/tools", "/guides")) {
            String html = mockMvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).as("%s no legacy email or 401 Google Forms", path)
                    .doesNotContain("cheongyakplanet@gmail.com")
                    .doesNotContain("docs.google.com/forms")
                    .contains("contact@datedate.site")
                    .contains("href=\"/contact\"");
        }
    }
}
