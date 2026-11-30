package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

/** BigQuery REST 작업 제출 형식 — 쿼리 작업·멀티파트 적재 작업 (ADR common/analytics/0002). */
class BigQueryRestClientTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private MockWebServer server;
    private BigQueryRestClient client;

    @BeforeEach
    void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        GoogleAccessTokenProvider tokens = mock(GoogleAccessTokenProvider.class);
        when(tokens.accessToken()).thenReturn("tok");
        String root = server.url("/").toString().replaceAll("/$", "");
        client = new BigQueryRestClient(RestClient.create(), tokens, root, "datedate-analytics", "asia-northeast3");
    }

    @AfterEach
    void tearDown() throws Exception {
        server.shutdown();
    }

    @Test
    @DisplayName("submitQuery — jobs.insert 에 표준 SQL·위치를 싣고 Bearer 토큰을 보낸다")
    void submitQueryPostsStandardSqlJob() throws Exception {
        server.enqueue(json("{\"jobReference\":{\"jobId\":\"job_1\"},\"status\":{\"state\":\"RUNNING\"}}"));

        BigQueryRestClient.JobSubmission result = client.submitQuery("SELECT 1");

        assertThat(result.failed()).isFalse();
        assertThat(result.jobId()).isEqualTo("job_1");
        assertThat(result.state()).isEqualTo("RUNNING");

        RecordedRequest request = server.takeRequest();
        assertThat(request.getPath()).isEqualTo("/bigquery/v2/projects/datedate-analytics/jobs");
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer tok");
        JsonNode body = MAPPER.readTree(request.getBody().readUtf8());
        assertThat(body.path("configuration").path("query").path("query").asText()).isEqualTo("SELECT 1");
        assertThat(body.path("configuration").path("query").path("useLegacySql").asBoolean(true)).isFalse();
        assertThat(body.path("jobReference").path("location").asText()).isEqualTo("asia-northeast3");
    }

    @Test
    @DisplayName("제출 응답에 errorResult 가 있으면 failed() — reason·message 를 담는다")
    void errorResultMeansFailed() {
        server.enqueue(json("{\"jobReference\":{\"jobId\":\"job_2\"},\"status\":{\"state\":\"DONE\","
                + "\"errorResult\":{\"reason\":\"billingNotEnabled\",\"message\":\"Billing has not been enabled\"}}}"));

        BigQueryRestClient.JobSubmission result = client.submitQuery("SELECT 1");

        assertThat(result.failed()).isTrue();
        assertThat(result.error()).isEqualTo("billingNotEnabled: Billing has not been enabled");
    }

    @Test
    @DisplayName("loadNewlineDelimitedJson — 멀티파트 업로드로 작업 설정(WRITE_TRUNCATE)과 NDJSON 을 함께 보낸다")
    void loadUsesMultipartUploadWithTruncate() throws Exception {
        server.enqueue(json("{\"jobReference\":{\"jobId\":\"job_3\"},\"status\":{\"state\":\"PENDING\"}}"));
        ArrayNode schema = MAPPER.createArrayNode();
        schema.addObject().put("name", "schedule_id").put("type", "INTEGER");

        BigQueryRestClient.JobSubmission result = client.loadNewlineDelimitedJson(
                "datedate_mart", "schedule_snapshot_20261130", schema, "{\"schedule_id\":1}\n");

        assertThat(result.failed()).isFalse();
        RecordedRequest request = server.takeRequest();
        assertThat(request.getPath())
                .isEqualTo("/upload/bigquery/v2/projects/datedate-analytics/jobs?uploadType=multipart");
        String contentType = request.getHeader("Content-Type");
        assertThat(contentType).startsWith("multipart/related");
        String boundary = contentType.substring(contentType.indexOf("boundary=") + "boundary=".length());

        String body = request.getBody().readUtf8();
        String[] parts = body.split("--" + boundary);
        // [0] 빈 프리앰블, [1] 작업 설정, [2] 데이터, [3] "--\r\n" 종료
        assertThat(parts).hasSize(4);
        JsonNode job = MAPPER.readTree(parts[1].substring(parts[1].indexOf("\r\n\r\n") + 4).trim());
        JsonNode load = job.path("configuration").path("load");
        assertThat(load.path("destinationTable").path("datasetId").asText()).isEqualTo("datedate_mart");
        assertThat(load.path("destinationTable").path("tableId").asText()).isEqualTo("schedule_snapshot_20261130");
        assertThat(load.path("sourceFormat").asText()).isEqualTo("NEWLINE_DELIMITED_JSON");
        assertThat(load.path("writeDisposition").asText()).isEqualTo("WRITE_TRUNCATE");
        assertThat(load.path("schema").path("fields").get(0).path("name").asText()).isEqualTo("schedule_id");
        assertThat(parts[2]).contains("{\"schedule_id\":1}");
        assertThat(parts[3]).startsWith("--");
    }

    private static MockResponse json(String body) {
        return new MockResponse().setHeader("Content-Type", "application/json").setBody(body);
    }
}
