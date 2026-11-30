package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 서비스 계정 JSON 키로 OAuth2 JWT-bearer 흐름(RFC 7523)을 밟아 BigQuery 액세스 토큰을 얻는다.
 *
 * <p>Google 클라이언트 라이브러리를 새로 들이지 않고 이미 쓰는 java-jwt(RS256)로 서명한다
 * (ADR common/analytics/0002). 키 파일은 토큰이 필요할 때 읽는다 — 경로가 틀려도 부팅은 막지 않는다.
 */
public class GoogleAccessTokenProvider {

    static final String DEFAULT_TOKEN_URI = "https://oauth2.googleapis.com/token";
    static final String BIGQUERY_SCOPE = "https://www.googleapis.com/auth/bigquery";
    private static final String GRANT_TYPE = "urn:ietf:params:oauth:grant-type:jwt-bearer";
    private static final long ASSERTION_LIFETIME_SECONDS = 3600;
    /** 만료 직전 토큰으로 호출하다 401 을 맞지 않도록 이만큼 일찍 갱신한다. */
    private static final long REFRESH_MARGIN_SECONDS = 60;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final RestClient restClient;
    private final Path credentialsFile;
    private final String tokenUri;
    private final Clock clock;

    private String cachedToken;
    private Instant expiresAt = Instant.EPOCH;

    public GoogleAccessTokenProvider(RestClient restClient, Path credentialsFile, String tokenUri, Clock clock) {
        this.restClient = restClient;
        this.credentialsFile = credentialsFile;
        this.tokenUri = tokenUri;
        this.clock = clock;
    }

    public synchronized String accessToken() {
        Instant now = clock.instant();
        if (cachedToken != null && now.isBefore(expiresAt.minusSeconds(REFRESH_MARGIN_SECONDS))) {
            return cachedToken;
        }
        JsonNode account = readJson(readCredentials());
        String clientEmail = account.path("client_email").asText("");
        if (clientEmail.isEmpty()) {
            throw new IllegalStateException("service account key has no client_email");
        }
        RSAPrivateKey privateKey = parsePrivateKey(account.path("private_key").asText(""));

        String assertion = JWT.create()
                .withIssuer(clientEmail)
                .withAudience(tokenUri)
                .withClaim("scope", BIGQUERY_SCOPE)
                .withIssuedAt(now)
                .withExpiresAt(now.plusSeconds(ASSERTION_LIFETIME_SECONDS))
                .sign(Algorithm.RSA256(null, privateKey));
        String form = "grant_type=" + encode(GRANT_TYPE) + "&assertion=" + encode(assertion);

        String body = restClient.post()
                .uri(tokenUri)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(String.class);
        JsonNode response = readJson(body);
        String token = response.path("access_token").asText("");
        if (token.isEmpty()) {
            throw new IllegalStateException("token response has no access_token");
        }
        cachedToken = token;
        expiresAt = now.plusSeconds(response.path("expires_in").asLong(ASSERTION_LIFETIME_SECONDS));
        return token;
    }

    /** PKCS#8 PEM({@code -----BEGIN PRIVATE KEY-----}) — 서비스 계정 키의 {@code private_key} 형식. */
    static RSAPrivateKey parsePrivateKey(String pem) {
        String base64 = pem
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        if (base64.isEmpty()) {
            throw new IllegalStateException("service account key has no private_key");
        }
        try {
            byte[] der = Base64.getDecoder().decode(base64);
            return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            throw new IllegalStateException("service account private_key is not a PKCS#8 RSA key", e);
        }
    }

    private String readCredentials() {
        if (credentialsFile == null) {
            throw new IllegalStateException("warehouse.credentials-file is not set");
        }
        try {
            return Files.readString(credentialsFile);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read service account key file: " + credentialsFile, e);
        }
    }

    private static JsonNode readJson(String json) {
        try {
            return MAPPER.readTree(json == null ? "" : json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("invalid JSON", e);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
