package me.singingsandhill.calendar.stock.presentation.api;

import me.singingsandhill.calendar.common.infrastructure.config.CorsConfig;
import me.singingsandhill.calendar.common.infrastructure.config.SecurityConfig;
import me.singingsandhill.calendar.datedate.domain.owner.OwnerRepository;
import me.singingsandhill.calendar.datedate.infrastructure.security.KakaoOAuth2UserService;
import me.singingsandhill.calendar.runner.domain.AdminRepository;
import me.singingsandhill.calendar.stock.application.bar.MinuteBarJobService;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 분봉 백필 관리자 API — 관리자 전용, 장중·중복 실행은 409 (ADR stock/observability/0005).
 */
@WebMvcTest(StockBarApiController.class)
@Import({CorsConfig.class, SecurityConfig.class})
class StockBarApiSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MinuteBarJobService jobService;

    @MockitoBean
    private MinuteBarRepository repository;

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
    @DisplayName("미인증 백필 요청은 어드민 로그인으로 리다이렉트되고 작업이 시작되지 않는다")
    void unauthenticatedBackfillIsDenied() throws Exception {
        mockMvc.perform(post("/api/stock/bars/backfill").param("from", "2026-12-01").param("to", "2026-12-22"))
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrlPattern("/**/runners/admin/login"));
        verify(jobService, never()).startBackfill(any(), any());
    }

    @Test
    @DisplayName("관리자 백필은 202, 장중이면 409 와 사유를 돌려준다")
    void adminBackfillAcceptedOrConflict() throws Exception {
        when(jobService.startBackfill(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 22)))
            .thenReturn(null)
            .thenThrow(new IllegalStateException("장중(08:00~15:35)에는 백필을 실행하지 않습니다"));

        mockMvc.perform(post("/api/stock/bars/backfill").param("from", "2026-12-01").param("to", "2026-12-22")
                .with(user("admin").roles("ADMIN")))
            .andExpect(status().isAccepted());
        mockMvc.perform(post("/api/stock/bars/backfill").param("from", "2026-12-01").param("to", "2026-12-22")
                .with(user("admin").roles("ADMIN")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("장중(08:00~15:35)에는 백필을 실행하지 않습니다"));
    }
}
