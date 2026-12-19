package me.singingsandhill.calendar.common.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * deploy/deploy.sh 의 edge gate 가 기대하는 앱 동작 계약.
 *
 * <p>게이트는 메인 호스트의 보호 경로({@code EDGE_PROTECTED_PATH})가 로그인 화면으로 리다이렉트되는지 보고
 * X-Forwarded-Proto 계약(https 리다이렉트)을 확인한다. 2026-12-19 에 그 경로(/trading)가 서브도메인 분리
 * (ADR common/seo/0021)로 메인에서 404 가 되면서 게이트가 180초 타임아웃 → 정상 이미지가 롤백됐다.
 * 앱 라우팅을 바꿀 때 이 테스트가 먼저 깨지게 한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeployEdgeGateContractTest {

    private static final Pattern PATH_VAR = Pattern.compile("^EDGE_PROTECTED_PATH=\"([^\"]+)\"", Pattern.MULTILINE);
    private static final Pattern DOMAIN_VAR = Pattern.compile("^DOMAIN=\"([^\"]+)\"", Pattern.MULTILINE);

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("edge gate 가 찌르는 메인 호스트 보호 경로는 비로그인 요청을 /login 으로 리다이렉트한다")
    void edgeGateProbeRedirectsToLogin() throws Exception {
        String script = Files.readString(Path.of("deploy/deploy.sh"), StandardCharsets.UTF_8);
        Matcher path = PATH_VAR.matcher(script);
        Matcher domain = DOMAIN_VAR.matcher(script);
        assertThat(path.find()).as("deploy.sh 에 EDGE_PROTECTED_PATH 정의").isTrue();
        assertThat(domain.find()).as("deploy.sh 에 DOMAIN 정의").isTrue();

        MockHttpServletResponse res = mockMvc.perform(get(path.group(1))
                        .header("X-Forwarded-Proto", "https")
                        .with(request -> {
                            request.setServerName(domain.group(1));
                            return request;
                        }))
                .andReturn().getResponse();

        assertThat(res.getStatus()).as("%s status", path.group(1)).isBetween(300, 399);
        assertThat(res.getRedirectedUrl()).as("%s Location", path.group(1)).endsWith("/login");
    }
}
