package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import me.singingsandhill.calendar.common.infrastructure.config.CorsConfig;
import me.singingsandhill.calendar.common.infrastructure.config.SecurityConfig;
import me.singingsandhill.calendar.common.presentation.LocaleLinks;
import me.singingsandhill.calendar.common.presentation.dto.SeoMetadata;
import me.singingsandhill.calendar.datedate.application.dto.InsightsOverviewDto;
import me.singingsandhill.calendar.datedate.application.exception.OwnerIdTakenException;
import me.singingsandhill.calendar.datedate.application.dto.PopularItemDto;
import me.singingsandhill.calendar.datedate.application.service.InsightsService;
import me.singingsandhill.calendar.datedate.application.service.OwnerService;
import me.singingsandhill.calendar.datedate.application.service.PopularityService;
import me.singingsandhill.calendar.datedate.application.service.SeoService;
import me.singingsandhill.calendar.datedate.domain.owner.OwnerRepository;
import me.singingsandhill.calendar.datedate.domain.usecase.UseCaseSlugs;
import me.singingsandhill.calendar.datedate.infrastructure.security.KakaoOAuth2UserService;
import me.singingsandhill.calendar.runner.domain.AdminRepository;

@WebMvcTest(HomeController.class)
@Import({CorsConfig.class, SecurityConfig.class})
class HomeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OwnerService ownerService;

    @MockitoBean
    private SeoService seoService;

    @MockitoBean
    private PopularityService popularityService;

    @MockitoBean
    private InsightsService insightsService;

    @MockitoBean(name = "localeLinks")
    private LocaleLinks localeLinks;

    @MockitoBean
    private AdminRepository adminRepository;

    @MockitoBean
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private OwnerRepository ownerRepository;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    @MockitoBean
    private KakaoOAuth2UserService kakaoOAuth2UserService;

    @BeforeEach
    void stubDefaults() {
        when(seoService.getHomeSeo()).thenReturn(SeoMetadata.builder().title("DateDate").build());
        when(localeLinks.href(anyString())).thenAnswer(inv -> inv.getArgument(0));
        when(popularityService.getPopularLocations()).thenReturn(List.of());
        when(popularityService.getPopularMenus()).thenReturn(List.of());
        when(insightsService.getInsightsOverview())
                .thenReturn(new InsightsOverviewDto(0, 0, 0, 0, 0, null, null));
    }

    @Test
    @DisplayName("홈은 200 과 index 뷰를 렌더한다")
    void rendersIndex() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("index"));
    }

    @Test
    @DisplayName("시나리오 그리드는 UseCaseSlugs.ALL 의 모든 슬러그 카드를 노출한다 (그리드-슬러그 동기화 가드)")
    void scenarioGridCoversAllUseCaseSlugs() throws Exception {
        String html = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 푸터도 전체 슬러그 링크를 렌더하므로 반드시 시나리오 섹션 범위로 한정해 검사한다
        int gridStart = html.indexOf("scenarios-grid");
        assertThat(gridStart).as("홈에 scenarios-grid 섹션이 있어야 한다").isPositive();
        String grid = html.substring(gridStart, html.indexOf("</section>", gridStart));

        for (String slug : UseCaseSlugs.ALL) {
            assertThat(grid)
                    .as("시나리오 그리드에 /use-cases/%s 카드가 있어야 한다", slug)
                    .contains("/use-cases/" + slug);
        }
        assertThat(grid)
                .as("시나리오 섹션 하단에 /use-cases 허브 링크가 있어야 한다")
                .contains("href=\"/use-cases\"");
    }

    @Test
    @DisplayName("홈 본문 가이드 섹션은 /guides 허브와 정선 기사 5편 전체로 연결된다 (ADR common/seo/0018)")
    void homeGuidesSectionCoversAllCuratedGuides() throws Exception {
        String html = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        int sectionStart = html.indexOf("home-guides-section");
        assertThat(sectionStart).as("홈에 home-guides-section 이 있어야 한다").isPositive();
        String section = html.substring(sectionStart, html.indexOf("</section>", sectionStart));

        assertThat(section).contains("href=\"/guides\"");
        for (String slug : me.singingsandhill.calendar.datedate.domain.guide.GuideSlugs.slugs()) {
            assertThat(section)
                    .as("홈 가이드 섹션에 /guides/%s 카드가 있어야 한다", slug)
                    .contains("/guides/" + slug);
        }
    }

    @Test
    @DisplayName("홈 예시 ID 는 구식 2025 문자열 대신 2026 을 사용한다")
    void homeUsesCurrent2026ExampleIds() throws Exception {
        String html = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .doesNotContain("japan-trip-2025")
                .doesNotContain("my-team-2025")
                .contains("japan-trip-2026");
    }

    @Test
    @DisplayName("홈 FAQ 는 핵심 3문항만 요약 노출하고 전체 /faq 로 연결해 내부 중복을 줄인다")
    void homeFaqShowsTopThreeAndLinksToFaqPage() throws Exception {
        String html = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        int faqStart = html.indexOf("class=\"faq-section\"");
        assertThat(faqStart).as("홈에 faq-section 이 있어야 한다").isPositive();
        String faqSection = html.substring(faqStart, html.indexOf("</section>", faqStart));

        assertThat(faqSection)
                .contains("id=\"faq-answer-1\"")
                .contains("id=\"faq-answer-2\"")
                .contains("id=\"faq-answer-3\"")
                .doesNotContain("id=\"faq-answer-4\"")
                .doesNotContain("id=\"faq-answer-5\"")
                .doesNotContain("id=\"faq-answer-6\"")
                .contains("href=\"/faq\"");
    }

    @Test
    @DisplayName("GET /contact 는 200 과 contact 뷰를 렌더한다 (ADR common/seo/0019)")
    void rendersContact() throws Exception {
        when(seoService.getContactSeo()).thenReturn(SeoMetadata.builder().title("Contact").build());
        mockMvc.perform(get("/contact"))
                .andExpect(status().isOk())
                .andExpect(view().name("contact"));
    }

    @Test
    @DisplayName("홈 히어로 하단 탐색 1줄이 /tools·/guides·/use-cases 로 연결된다")
    void homeHeroIncludesQuickLinks() throws Exception {
        String html = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        int quickStart = html.indexOf("hero-quick-links");
        assertThat(quickStart).as("홈 히어로에 hero-quick-links 가 있어야 한다").isPositive();
        String nav = html.substring(quickStart, html.indexOf("</nav>", quickStart));
        assertThat(nav)
                .contains("href=\"/tools\"")
                .contains("href=\"/guides\"")
                .contains("href=\"/use-cases\"");
    }

    @Test
    @DisplayName("통계 스트립 숫자는 천단위 구분자로 렌더된다")
    void formatsStatsWithThousandsSeparator() throws Exception {
        when(insightsService.getInsightsOverview())
                .thenReturn(new InsightsOverviewDto(12345, 678, 0, 0, 9012, null, null));

        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("12,345")))
                .andExpect(content().string(containsString("9,012")));
    }

    @Test
    @DisplayName("인기 장소/메뉴가 모두 비면 popular 섹션을 렌더하지 않는다")
    void hidesPopularSectionWhenEmpty() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("popular-section"))));
    }

    @Test
    @DisplayName("인기 항목이 있으면 한국어 홈에서 popular 섹션에 이름이 렌더된다")
    void rendersPopularSectionWithItems() throws Exception {
        when(popularityService.getPopularLocations()).thenReturn(List.of(
                new PopularItemDto("강남역", null, 5, LocalDateTime.of(2026, 7, 1, 12, 0))));

        mockMvc.perform(get("/").param("lang", "ko"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("popular-section")))
                .andExpect(content().string(containsString("강남역")));
    }

    @Test
    @DisplayName("영어 홈에서는 한글 UGC 인기 장소·메뉴 섹션을 숨긴다 (언어 혼재 차단, ADR datedate/domain/0014)")
    void hidesPopularSectionOnEnglishLocale() throws Exception {
        when(popularityService.getPopularLocations()).thenReturn(List.of(
                new PopularItemDto("강남역", null, 5, LocalDateTime.of(2026, 7, 1, 12, 0))));

        mockMvc.perform(get("/").param("lang", "en"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("popular-section"))))
                .andExpect(content().string(not(containsString("강남역"))));
    }

    @Test
    @DisplayName("직접 입력한 ID 는 기존대로 get-or-create — 재진입이 정상 (회귀 가드)")
    void typedIdKeepsGetOrCreateReentry() throws Exception {
        when(localeLinks.redirect(anyString())).thenAnswer(inv -> "redirect:" + inv.getArgument(0));

        mockMvc.perform(post("/start").param("ownerId", "my-crew").with(csrf()))
                .andExpect(redirectedUrl("/my-crew"));

        verify(ownerService).getOrCreateOwner("my-crew", null);
        verify(ownerService, never()).createOwner(anyString(), any());
    }

    @Test
    @DisplayName("랜덤 생성 ID 는 strict-create — 미사용이면 그대로 생성한다")
    void generatedIdIsCreatedStrictly() throws Exception {
        when(localeLinks.redirect(anyString())).thenAnswer(inv -> "redirect:" + inv.getArgument(0));

        mockMvc.perform(post("/start")
                        .param("ownerId", "brave-otter-4821")
                        .param("generated", "true")
                        .with(csrf()))
                .andExpect(redirectedUrl("/brave-otter-4821"));

        verify(ownerService).createOwner("brave-otter-4821", null);
        verify(ownerService, never()).getOrCreateOwner(anyString(), any());
    }

    @Test
    @DisplayName("랜덤 생성 ID 가 그 사이 점유됐으면 남의 페이지로 보내지 않고 홈에서 알린다")
    void generatedIdCollisionGoesHomeWithError() throws Exception {
        when(localeLinks.redirect(anyString())).thenAnswer(inv -> "redirect:" + inv.getArgument(0));
        when(ownerService.createOwner("brave-otter-4821", null))
                .thenThrow(new OwnerIdTakenException("brave-otter-4821"));

        mockMvc.perform(post("/start")
                        .param("ownerId", "brave-otter-4821")
                        .param("generated", "true")
                        .with(csrf()))
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attribute("errorMessage", containsString("brave-otter-4821")));
    }
}
