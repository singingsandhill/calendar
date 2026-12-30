package me.singingsandhill.calendar.trading.presentation.controller;

import me.singingsandhill.calendar.common.infrastructure.config.CorsConfig;
import me.singingsandhill.calendar.common.infrastructure.config.SecurityConfig;
import me.singingsandhill.calendar.datedate.domain.owner.OwnerRepository;
import me.singingsandhill.calendar.datedate.infrastructure.security.KakaoOAuth2UserService;
import me.singingsandhill.calendar.runner.domain.AdminRepository;
import me.singingsandhill.calendar.trading.application.service.ProfitService;
import me.singingsandhill.calendar.trading.application.service.TradingAnalyticsService;
import me.singingsandhill.calendar.trading.application.service.TradingBotService;
import me.singingsandhill.calendar.trading.infrastructure.config.TradingProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 코인 대시보드: 상태 줄·추세 판단 카드·보호 모드 배너·다른 봇 칩이 렌더된다 (ADR stock/observability/0006). */
@WebMvcTest(TradingDashboardController.class)
@Import({CorsConfig.class, SecurityConfig.class})
class TradingDashboardPageTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private TradingBotService tradingBotService;
    @MockitoBean private ProfitService profitService;
    @MockitoBean private TradingAnalyticsService analyticsService;
    @MockitoBean private TradingProperties tradingProperties;
    @MockitoBean private AdminRepository adminRepository;
    @MockitoBean private PasswordEncoder passwordEncoder;
    @MockitoBean private OwnerRepository ownerRepository;
    @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;
    @MockitoBean private KakaoOAuth2UserService kakaoOAuth2UserService;

    @BeforeEach
    void setUp() {
        TradingProperties real = new TradingProperties();
        real.getBot().setMarket("KRW-BTC");
        when(tradingProperties.getBot()).thenReturn(real.getBot());
    }

    @Test
    void rendersTrendCardsStatusLineAndBotChips() throws Exception {
        String html = mockMvc.perform(get("/trading").with(user("admin").roles("ADMIN")))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(html).contains("BTC Trading Bot").doesNotContain("ADA Trading Bot")
            .contains("id=\"gs-mode\"").contains("id=\"gs-other-text\"")
            .contains("id=\"protect-banner\"").contains("id=\"trend-root\"").contains("id=\"legacy-root\"")
            .contains("id=\"tr-sleeves\"").contains("id=\"tr-ver-missing\"")
            .contains("/js/trading-trend.js");

        String dump = System.getenv("PAGE_DUMP_DIR");
        if (dump != null) {
            Files.writeString(Path.of(dump, "trading-dashboard.html"), html);
        }
    }
}
