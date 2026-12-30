package me.singingsandhill.calendar.stock.presentation.controller;

import static org.mockito.ArgumentMatchers.any;
import java.util.List;
import java.time.LocalDate;
import java.math.BigDecimal;
import me.singingsandhill.calendar.stock.domain.position.StockCloseReason;
import me.singingsandhill.calendar.stock.domain.position.StockPosition;
import me.singingsandhill.calendar.common.infrastructure.config.CorsConfig;
import me.singingsandhill.calendar.common.infrastructure.config.SecurityConfig;
import me.singingsandhill.calendar.datedate.domain.owner.OwnerRepository;
import me.singingsandhill.calendar.datedate.infrastructure.security.KakaoOAuth2UserService;
import me.singingsandhill.calendar.runner.domain.AdminRepository;
import me.singingsandhill.calendar.stock.application.service.GapPullbackBotService;
import me.singingsandhill.calendar.stock.application.service.ScreeningService;
import me.singingsandhill.calendar.stock.application.service.StockPositionService;
import me.singingsandhill.calendar.stock.application.service.StockPerformanceService;
import me.singingsandhill.calendar.common.presentation.time.KstFormatter;
import java.util.Map;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 주식 대시보드 페이지의 공용 크롬 및 관리자 접근 가드 (ADR common/security/0007).
 *
 * <p>토스트 컨테이너가 {@code stock/fragments/header :: navbar} 밖에 있으면 페이지에 포함되지 않아
 * 봇 start/stop·긴급청산 결과 토스트가 전부 조용히 버려진다. 이 테스트는 fragment 경계와
 * 대시보드 관리자 접근 제어를 함께 고정한다.
 */
@WebMvcTest(StockDashboardController.class)
@Import({CorsConfig.class, SecurityConfig.class, KstFormatter.class})
class StockDashboardPageTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GapPullbackBotService botService;

    @MockitoBean
    private ScreeningService screeningService;

    @MockitoBean
    private StockPositionService positionService;

    @MockitoBean
    private StockProperties stockProperties;

    @MockitoBean
    private StockPerformanceService performanceService;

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
    void setUp() {
        when(botService.getStatus()).thenReturn(new GapPullbackBotService.BotStatus(
                false, false, false, 0, 0, "IDLE", null, null, 0, null, "PAPER", null));
    }

    @Test
    @DisplayName("관리자 세션에서 공용 navbar fragment 가 토스트 컨테이너를 함께 렌더한다")
    void navbarFragmentIncludesToastContainer() throws Exception {
        String html = mockMvc.perform(get("/stock").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("id=\"toast-container\"");
    }

    @Test
    @DisplayName("미인증 /stock 접근은 어드민 로그인으로 리다이렉트된다")
    void unauthenticatedDashboardRedirectsToAdminLogin() throws Exception {
        mockMvc.perform(get("/stock"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/**/runners/admin/login"));
    }

    @Test
    @DisplayName("비관리자(ROLE_USER)의 /stock 접근은 403 으로 거부된다")
    void nonAdminDashboardIsForbidden() throws Exception {
        mockMvc.perform(get("/stock").with(user("op").roles("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("당일 청산 포지션이 있어도 대시보드가 렌더된다 (2026-12-24 500 회귀)")
    void dashboardRendersClosedPositions() throws Exception {
        StockPosition loss = StockPosition.open("027360", LocalDate.now(), new BigDecimal("4705"), 19,
            new BigDecimal("4610.9"), new BigDecimal("4775"));
        loss.closeRemaining(new BigDecimal("4575"), StockCloseReason.STOP_LOSS,
            new BigDecimal("0.00015"), new BigDecimal("0.002"));
        StockPosition win = StockPosition.open("054920", LocalDate.now(), new BigDecimal("7270"), 13,
            new BigDecimal("7157.7"), new BigDecimal("7640"));
        win.closeRemaining(new BigDecimal("7590"), StockCloseReason.TP1,
            new BigDecimal("0.00015"), new BigDecimal("0.002"));
        when(positionService.getClosedPositions(any())).thenReturn(List.of(loss, win));

        String html = mockMvc.perform(get("/stock").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("027360").contains("-₩").contains("+₩")
            .contains("id=\"ins-perf\"").contains("id=\"ins-bars\"").contains("/js/stock-insights.js");
        String dump = System.getenv("PAGE_DUMP_DIR");
        if (dump != null) {
            java.nio.file.Files.writeString(java.nio.file.Path.of(dump, "stock-dashboard.html"), html);
        }
    }

    @Test
    @DisplayName("기록 화면: 종목명·MFE/MAE·규칙 열과 CSV 링크를 렌더한다 (ADR stock/observability/0006)")
    void historyRendersNamesExcursionsAndRule() throws Exception {
        StockPosition p = StockPosition.open("027360", LocalDate.of(2026, 12, 24), new BigDecimal("4705"), 19,
            new BigDecimal("4610.9"), new BigDecimal("4775"));
        p.closeRemaining(new BigDecimal("4575"), StockCloseReason.STOP_LOSS,
            new BigDecimal("0.00015"), new BigDecimal("0.002"));
        when(positionService.getPositionsInRange(any(), any())).thenReturn(List.of(p));
        when(performanceService.stockNames(any())).thenReturn(Map.of(
            StockPerformanceService.key("027360", LocalDate.of(2026, 12, 24)), "아주IB투자"));

        String html = mockMvc.perform(get("/stock/history?from=2026-12-01&to=2026-12-31")
                .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("027360").contains("MFE").contains("MAE")
            .contains("고점 추적·눌림 3분")
            .contains("/api/stock/performance/trades.csv?from=2026-12-01&amp;to=2026-12-31");
    }

    @Test
    @DisplayName("설정 화면: 실제 손절 규칙·일일 손절 한도·최저 주가·모드를 보여 준다 (예전 -5% 표기 제거)")
    void settingsShowsEffectiveRules() throws Exception {
        StockProperties real = new StockProperties();
        when(stockProperties.getBot()).thenReturn(real.getBot());
        when(stockProperties.getScreening()).thenReturn(real.getScreening());
        when(stockProperties.getEntry()).thenReturn(real.getEntry());
        when(stockProperties.getExit()).thenReturn(real.getExit());
        when(stockProperties.getRisk()).thenReturn(real.getRisk());
        when(stockProperties.getTrading()).thenReturn(real.getTrading());
        when(performanceService.currentRule()).thenReturn(StockPerformanceService.RULE_VERSIONS.get(1));

        String html = mockMvc.perform(get("/stock/settings").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("눌림 저점 -1.0%").contains("진입가 -2.0%")
            .contains("손절 1건 후 그날 신규 진입 중단")
            .contains("500원 이상")
            .contains("PAPER 모의 매매")
            .contains("ETF·ETN 0%")
            .contains("반등 0.5%·일일 손절 1회")
            .doesNotContain(">-5.0%<");
    }
}
