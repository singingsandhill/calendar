package me.singingsandhill.calendar.common.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
 * deploy/deploy.sh·deploy/compose.yaml 의 엣지 게이트 및 nginx 동기화 계약.
 *
 * <p>1) 게이트는 메인 호스트의 보호 경로({@code EDGE_PROTECTED_PATH})가 로그인 화면으로 리다이렉트되는지 보고
 * X-Forwarded-Proto 계약(https 리다이렉트)을 확인한다. 2026-12-19 에 그 경로(/trading)가 서브도메인 분리
 * (ADR common/seo/0021)로 메인에서 404 가 되면서 게이트가 180초 타임아웃 → 정상 이미지가 롤백됐다.
 *
 * <p>2) 2026-12-20 에 {@code compose.yaml} 의 단일 파일 바인드 마운트({@code datedate.conf})와
 * {@code rsync} 원자적 교체가 겹쳐 nginx 컨테이너가 구 inode(서브도메인 미등록)를 계속 물고 무한 301 루프를 냈다.
 * 디렉터리 마운트·게이트 전 nginx 동기화·서브도메인 엣지 프로브 계약을 함께 고정한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeployEdgeGateContractTest {

    private static final Pattern PATH_VAR = Pattern.compile("^EDGE_PROTECTED_PATH=\"([^\"]+)\"", Pattern.MULTILINE);
    private static final Pattern DOMAIN_VAR = Pattern.compile("^DOMAIN=\"([^\"]+)\"", Pattern.MULTILINE);
    private static final Pattern SUBDOMAINS_VAR = Pattern.compile("^EDGE_SUBDOMAINS=\\(([^)]+)\\)", Pattern.MULTILINE);
    private static final Pattern SUBDOMAIN_PATH_VAR =
            Pattern.compile("^EDGE_SUBDOMAIN_PATH=\"([^\"]+)\"", Pattern.MULTILINE);
    private static final Pattern QUOTED_TOKEN = Pattern.compile("\"([^\"]+)\"");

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

    @Test
    @DisplayName("edge gate 서브도메인 프로브는 nginx server_name 에 등록돼 있고 앱에서 200·noindex 로 응답한다")
    void edgeGateSubdomainProbesMatchNginxAndReturn200() throws Exception {
        String script = Files.readString(Path.of("deploy/deploy.sh"), StandardCharsets.UTF_8);
        String nginxConf = Files.readString(Path.of("deploy/nginx/datedate.conf"), StandardCharsets.UTF_8);

        Matcher domain = DOMAIN_VAR.matcher(script);
        Matcher subs = SUBDOMAINS_VAR.matcher(script);
        Matcher subPath = SUBDOMAIN_PATH_VAR.matcher(script);
        assertThat(domain.find()).as("deploy.sh 에 DOMAIN 정의").isTrue();
        assertThat(subs.find()).as("deploy.sh 에 EDGE_SUBDOMAINS 정의").isTrue();
        assertThat(subPath.find()).as("deploy.sh 에 EDGE_SUBDOMAIN_PATH 정의").isTrue();

        List<String> hosts = new ArrayList<>();
        Matcher token = QUOTED_TOKEN.matcher(subs.group(1));
        while (token.find()) {
            hosts.add(token.group(1).replace("$DOMAIN", domain.group(1)));
        }
        assertThat(hosts)
                .as("서브도메인 엣지 프로브 목록")
                .containsExactlyInAnyOrder("runners." + domain.group(1), "admin." + domain.group(1));

        for (String host : hosts) {
            assertThat(nginxConf)
                    .as("datedate.conf server_name 에 %s 포함", host)
                    .containsPattern("server_name\\s+[^;]*" + Pattern.quote(host) + "[\\s;]");

            MockHttpServletResponse res = mockMvc.perform(get(subPath.group(1))
                            .header("X-Forwarded-Proto", "https")
                            .with(request -> {
                                request.setServerName(host);
                                return request;
                            }))
                    .andReturn().getResponse();

            assertThat(res.getStatus()).as("%s%s status", host, subPath.group(1)).isEqualTo(200);
            assertThat(res.getHeader("X-Robots-Tag"))
                    .as("%s%s X-Robots-Tag", host, subPath.group(1))
                    .isEqualTo("noindex, nofollow");
        }
    }

    @Test
    @DisplayName("compose.yaml 은 nginx 설정과 유지보수 페이지를 단일 파일이 아닌 디렉터리로 바인드 마운트한다")
    void composeMountsNginxConfigAsDirectory() throws Exception {
        String compose = Files.readString(Path.of("deploy/compose.yaml"), StandardCharsets.UTF_8);

        assertThat(compose)
                .as("datedate.conf 단일 파일 마운트 금지 (rsync inode 불일치 방지)")
                .doesNotContain("./deploy/nginx/datedate.conf:")
                .as("maintenance.html 단일 파일 마운트 금지 (rsync inode 불일치 방지)")
                .doesNotContain("./deploy/nginx/maintenance.html:");

        assertThat(compose)
                .as("nginx conf.d 디렉터리 마운트")
                .contains("./deploy/nginx:/etc/nginx/conf.d:ro")
                .as("nginx maintenance 디렉터리 마운트")
                .contains("./deploy/nginx:/usr/share/nginx/html/maintenance:ro");
    }

    @Test
    @DisplayName("deploy.sh 는 preflight 에서 nginx 마운트·문법을 검증하고 edge_gate 전에 nginx 를 동기화한다")
    void deployScriptSyncsNginxBeforeEdgeGate() throws Exception {
        String script = Files.readString(Path.of("deploy/deploy.sh"), StandardCharsets.UTF_8);

        assertThat(script)
                .as("preflight 에서 ./deploy/nginx 디렉터리 마운트 해석 검증")
                .contains("source: $APP_DIR/deploy/nginx$");
        assertThat(script)
                .as("edge_gate 실행 전 sync_nginx 로 설정 반영")
                .contains("if health_gate && sync_nginx && edge_gate; then");
    }
}
