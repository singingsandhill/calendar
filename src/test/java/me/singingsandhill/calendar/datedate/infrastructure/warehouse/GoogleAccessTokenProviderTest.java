package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.fasterxml.jackson.databind.ObjectMapper;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

/** 서비스 계정 JWT-bearer 토큰 교환 — 서명·클레임·캐시 (ADR common/analytics/0002). */
class GoogleAccessTokenProviderTest {

    private static final String CLIENT_EMAIL = "warehouse@datedate-analytics.iam.gserviceaccount.com";

    @TempDir
    Path tempDir;

    private MockWebServer server;
    private KeyPair keyPair;
    private Path keyFile;

    @BeforeEach
    void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keyPair = generator.generateKeyPair();
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                        .encodeToString(keyPair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        Map<String, String> key = new HashMap<>();
        key.put("type", "service_account");
        key.put("client_email", CLIENT_EMAIL);
        key.put("private_key", pem);
        keyFile = tempDir.resolve("sa.json");
        Files.writeString(keyFile, new ObjectMapper().writeValueAsString(key));
    }

    @AfterEach
    void tearDown() throws Exception {
        server.shutdown();
    }

    @Test
    @DisplayName("RS256 로 서명한 assertion(iss=client_email, aud=토큰 URI, scope=bigquery)을 폼으로 보내고 access_token 을 돌려준다")
    void exchangesSignedAssertionForAccessToken() throws Exception {
        server.enqueue(tokenResponse("tok-1", 3600));
        String tokenUri = server.url("/token").toString();
        GoogleAccessTokenProvider provider = new GoogleAccessTokenProvider(
                RestClient.create(), keyFile, tokenUri, Clock.systemUTC());

        assertThat(provider.accessToken()).isEqualTo("tok-1");

        RecordedRequest request = server.takeRequest();
        assertThat(request.getMethod()).isEqualTo("POST");
        assertThat(request.getHeader("Content-Type")).startsWith("application/x-www-form-urlencoded");
        Map<String, String> form = parseForm(request.getBody().readUtf8());
        assertThat(form.get("grant_type")).isEqualTo("urn:ietf:params:oauth:grant-type:jwt-bearer");

        DecodedJWT jwt = JWT.require(Algorithm.RSA256((RSAPublicKey) keyPair.getPublic(), null))
                .withIssuer(CLIENT_EMAIL)
                .withAudience(tokenUri)
                .build()
                .verify(form.get("assertion"));
        assertThat(jwt.getClaim("scope").asString()).isEqualTo(GoogleAccessTokenProvider.BIGQUERY_SCOPE);
    }

    @Test
    @DisplayName("만료 60초 전까지는 캐시를 쓰고, 그 뒤에는 새로 교환한다")
    void cachesUntilShortlyBeforeExpiry() {
        server.enqueue(tokenResponse("tok-1", 3600));
        server.enqueue(tokenResponse("tok-2", 3600));
        MutableClock clock = new MutableClock(Instant.parse("2026-11-30T00:00:00Z"));
        GoogleAccessTokenProvider provider = new GoogleAccessTokenProvider(
                RestClient.create(), keyFile, server.url("/token").toString(), clock);

        assertThat(provider.accessToken()).isEqualTo("tok-1");
        clock.instant = Instant.parse("2026-11-30T00:58:00Z");
        assertThat(provider.accessToken()).isEqualTo("tok-1");
        assertThat(server.getRequestCount()).isEqualTo(1);

        clock.instant = Instant.parse("2026-11-30T00:59:30Z");
        assertThat(provider.accessToken()).isEqualTo("tok-2");
        assertThat(server.getRequestCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("키 파일 경로가 없으면 외부 호출 없이 IllegalStateException — 호출측이 fail-soft 로 삼킨다")
    void missingCredentialsFileFailsWithoutCallingTokenEndpoint() {
        GoogleAccessTokenProvider provider = new GoogleAccessTokenProvider(
                RestClient.create(), null, server.url("/token").toString(), Clock.systemUTC());

        assertThatThrownBy(provider::accessToken)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("credentials-file");
        assertThat(server.getRequestCount()).isZero();
    }

    private static MockResponse tokenResponse(String token, long expiresIn) {
        return new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("{\"access_token\":\"" + token + "\",\"expires_in\":" + expiresIn + ",\"token_type\":\"Bearer\"}");
    }

    private static Map<String, String> parseForm(String body) {
        Map<String, String> form = new HashMap<>();
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            form.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return form;
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
