package me.singingsandhill.calendar.stock.presentation.api;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import me.singingsandhill.calendar.common.infrastructure.config.CorsConfig;
import me.singingsandhill.calendar.common.infrastructure.config.SecurityConfig;
import me.singingsandhill.calendar.datedate.domain.owner.OwnerRepository;
import me.singingsandhill.calendar.datedate.infrastructure.security.KakaoOAuth2UserService;
import me.singingsandhill.calendar.runner.domain.AdminRepository;
import me.singingsandhill.calendar.stock.application.service.GapPullbackBotService;

/**
 * 주식 봇 대시보드·조회·제어 API 전면 관리자 전용 가드 (ADR common/security/0007, 0005 후속 해소).
 *
 * {@code /stock}, {@code /stock/**}, {@code /api/stock/**} 전체가 {@code ROLE_ADMIN} 을
 * 요구해야 하며, 미인증 요청은 어드민 로그인({@code /runners/admin/login})으로 리다이렉트된다
 * — 크립토 {@code /trading}·{@code /api/trading/**} 선례(ADR common/security/0003, TradingApiSecurityTest)와 동형.
 */
@WebMvcTest(StockBotApiController.class)
@Import({CorsConfig.class, SecurityConfig.class})
class StockBotApiSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GapPullbackBotService botService;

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

    @Test
    @DisplayName("미인증 사용자의 긴급청산 호출은 어드민 로그인으로 리다이렉트되고 서비스까지 도달하지 않는다")
    void unauthenticatedEmergencyCloseIsDenied() throws Exception {
        mockMvc.perform(post("/api/stock/bot/emergency-close"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/**/runners/admin/login"));

        verify(botService, never()).emergencyCloseAll();
    }

    @Test
    @DisplayName("미인증 사용자의 봇 시작 호출은 차단되고 서비스까지 도달하지 않는다")
    void unauthenticatedStartIsDenied() throws Exception {
        mockMvc.perform(post("/api/stock/bot/start"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/**/runners/admin/login"));

        verify(botService, never()).start();
    }

    @Test
    @DisplayName("비관리자(ROLE_USER)의 봇 제어 호출은 403 으로 거부된다")
    void nonAdminControlIsForbidden() throws Exception {
        mockMvc.perform(post("/api/stock/bot/stop").with(user("op").roles("USER")))
                .andExpect(status().isForbidden());

        verify(botService, never()).stop();
    }

    @Test
    @DisplayName("관리자(ROLE_ADMIN)는 봇 제어 API 에 접근할 수 있다")
    void adminCanReachControl() throws Exception {
        when(botService.start()).thenReturn(true);

        mockMvc.perform(post("/api/stock/bot/start").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());

        verify(botService).start();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/stock",
            "/stock/history",
            "/stock/settings",
            "/api/stock/bot/status",
            "/api/stock/positions/open",
            "/api/stock/monitoring/active",
            "/api/stock/events"
    })
    @DisplayName("미인증 사용자의 주식 대시보드·조회 API 접근은 어드민 로그인으로 리다이렉트된다")
    void unauthenticatedReadEndpointsRedirectToAdminLogin(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/**/runners/admin/login"));

        verify(botService, never()).getStatus();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/stock",
            "/api/stock/bot/status",
            "/api/stock/positions/open",
            "/api/stock/monitoring/active",
            "/api/stock/events"
    })
    @DisplayName("카카오 로그인 사용자(ROLE_USER)는 주식 대시보드·조회 API 에 접근할 수 없다 (403)")
    void kakaoUserCannotReadStockEndpoints(String path) throws Exception {
        mockMvc.perform(get(path)
                        .with(oauth2Login().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());

        verify(botService, never()).getStatus();
    }

    @Test
    @DisplayName("관리자(ROLE_ADMIN)는 봇 상태 조회 API 에서 운영 모드와 PAPER 가용 예수금을 확인한다 (ADR stock/modes/0004)")
    void adminCanReadStatusWithModeAndPaperAvailableCash() throws Exception {
        when(botService.getStatus()).thenReturn(new GapPullbackBotService.BotStatus(
            true, false, false, 3, 1, "TRADING", null, null, 0, null,
            "PAPER", new BigDecimal("8997849.70")));

        mockMvc.perform(get("/api/stock/bot/status").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("PAPER"))
                .andExpect(jsonPath("$.paperAvailableCash").value(8997849.70));
    }
}
