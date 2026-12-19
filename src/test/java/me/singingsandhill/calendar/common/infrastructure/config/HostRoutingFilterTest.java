package me.singingsandhill.calendar.common.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 호스트별 영역 분리 계약 (ADR common/seo/0021).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HostRoutingFilterTest {

    @Autowired
    private MockMvc mockMvc;

    private static MockHttpServletRequestBuilder on(String host, String uri) {
        return get(uri).with(request -> {
            request.setServerName(host);
            return request;
        });
    }

    @Test
    @DisplayName("메인 호스트의 /runners 와 하위 경로는 경로·쿼리를 유지한 채 러너 호스트로 301")
    void mainHostRedirectsRunnersToSubdomain() throws Exception {
        mockMvc.perform(on("datedate.site", "/runners"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "https://runners.datedate.site/runners"));
        mockMvc.perform(on("datedate.site", "/runners/runs/7").queryParam("tab", "a"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "https://runners.datedate.site/runners/runs/7?tab=a"));
        mockMvc.perform(on("www.datedate.site", "/runners/admin/login"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "https://runners.datedate.site/runners/admin/login"));
    }

    @Test
    @DisplayName("메인 호스트의 주식·트레이딩 경로는 로그인 여부와 무관하게 404 — 로그인 화면으로 보내지 않는다")
    void mainHostHidesAdminPaths() throws Exception {
        for (String path : new String[] {"/stock", "/stock/history", "/trading", "/trading/portfolio",
                "/api/stock/status", "/api/trading/status"}) {
            mockMvc.perform(on("datedate.site", path)).andExpect(status().isNotFound());
        }
        mockMvc.perform(on("datedate.site", "/stock").with(user("admin").roles("ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("메인 호스트의 일정 조율 페이지는 그대로 서빙된다")
    void mainHostServesDatedatePages() throws Exception {
        mockMvc.perform(on("datedate.site", "/")).andExpect(status().isOk());
        mockMvc.perform(on("datedate.site", "/guides")).andExpect(status().isOk());
        mockMvc.perform(on("datedate.site", "/runners-club")).andExpect(status().is(org.hamcrest.Matchers.not(301)));
    }

    @Test
    @DisplayName("러너 호스트: 크루 페이지는 서빙, 루트는 /runners 로, 그 외는 메인·관리 호스트로 301, 색인 금지")
    void runnersHostServesOnlyRunners() throws Exception {
        mockMvc.perform(on("runners.datedate.site", "/runners"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"));
        mockMvc.perform(on("runners.datedate.site", "/css/runners.css")).andExpect(status().isOk());
        mockMvc.perform(on("runners.datedate.site", "/"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "https://runners.datedate.site/runners"));
        mockMvc.perform(on("runners.datedate.site", "/guides"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "https://datedate.site/guides"));
        mockMvc.perform(on("runners.datedate.site", "/stock"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "https://admin.datedate.site/stock"));
    }

    @Test
    @DisplayName("관리 호스트: 대시보드와 관리자 로그인은 이 호스트에서 처리, 루트는 /stock, 그 외는 301")
    void adminHostServesOnlyAdmin() throws Exception {
        mockMvc.perform(on("admin.datedate.site", "/runners/admin/login"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"));
        // 미로그인 → 같은 호스트의 관리자 로그인으로 (세션 쿠키가 호스트 한정이라 호스트를 바꾸면 안 된다)
        mockMvc.perform(on("admin.datedate.site", "/stock"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", org.hamcrest.Matchers.endsWith("/runners/admin/login")));
        mockMvc.perform(on("admin.datedate.site", "/stock").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
        mockMvc.perform(on("admin.datedate.site", "/"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "https://admin.datedate.site/stock"));
        mockMvc.perform(on("admin.datedate.site", "/runners/members"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "https://runners.datedate.site/runners/members"));
        mockMvc.perform(on("admin.datedate.site", "/guides"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", "https://datedate.site/guides"));
    }

    @Test
    @DisplayName("서브도메인 robots.txt 는 전체 차단, 메인 robots.txt 는 기존 파일")
    void robotsTxtPerHost() throws Exception {
        for (String host : new String[] {"runners.datedate.site", "admin.datedate.site"}) {
            String body = mockMvc.perform(on(host, "/robots.txt"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(body).isEqualTo("User-agent: *\nDisallow: /\n");
        }
        String main = mockMvc.perform(on("datedate.site", "/robots.txt"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(main).contains("Sitemap: https://datedate.site/sitemap.xml");
    }

    @Test
    @DisplayName("알 수 없는 호스트(localhost·배포 게이트 내부 호출)에는 분리 규칙을 적용하지 않는다")
    void unknownHostPassesThrough() throws Exception {
        mockMvc.perform(on("localhost", "/runners")).andExpect(status().isOk());
        mockMvc.perform(on("localhost", "/stock"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", org.hamcrest.Matchers.endsWith("/runners/admin/login")));
    }
}
