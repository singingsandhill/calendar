package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * BigQuery REST v2 의 작업 제출 두 가지만 감싼다 (ADR common/analytics/0002).
 *
 * <ul>
 *   <li>{@link #submitQuery} — 쿼리·스크립트 작업 ({@code jobs.insert}). 샌드박스에서도 허용되는 DDL
 *       ({@code CREATE OR REPLACE TABLE}) 로 마트를 갱신한다.</li>
 *   <li>{@link #loadNewlineDelimitedJson} — 멀티파트 업로드 적재 작업. GCS(결제 필요)를 거치지 않는다.</li>
 * </ul>
 *
 * <p>둘 다 제출만 하고 완료를 기다리지 않는다 — 제출 응답에 이미 실린 {@code status.errorResult}
 * 만 돌려준다. 이후 실패는 BigQuery 작업 기록(INFORMATION_SCHEMA.JOBS_BY_PROJECT)에 남는다.
 */
public class BigQueryRestClient {

    static final String DEFAULT_API_ROOT = "https://bigquery.googleapis.com";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final RestClient restClient;
    private final GoogleAccessTokenProvider tokens;
    private final String apiRoot;
    private final String projectId;
    private final String location;

    public BigQueryRestClient(RestClient restClient, GoogleAccessTokenProvider tokens,
                              String apiRoot, String projectId, String location) {
        this.restClient = restClient;
        this.tokens = tokens;
        this.apiRoot = apiRoot;
        this.projectId = projectId;
        this.location = location;
    }

    public JobSubmission submitQuery(String sql) {
        ObjectNode job = MAPPER.createObjectNode();
        ObjectNode query = job.putObject("configuration").putObject("query");
        query.put("query", sql);
        query.put("useLegacySql", false);
        putJobReference(job);

        String body = restClient.post()
                .uri(apiRoot + "/bigquery/v2/projects/{projectId}/jobs", projectId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(job.toString())
                .retrieve()
                .body(String.class);
        return JobSubmission.from(readJson(body));
    }

    /** 대상 테이블을 통째로 바꾼다(WRITE_TRUNCATE). 없으면 데이터셋 기본 만료(59일)로 새로 만든다. */
    public JobSubmission loadNewlineDelimitedJson(String datasetId, String tableId, ArrayNode schemaFields,
                                                  String ndjson) {
        ObjectNode job = MAPPER.createObjectNode();
        ObjectNode load = job.putObject("configuration").putObject("load");
        ObjectNode destination = load.putObject("destinationTable");
        destination.put("projectId", projectId);
        destination.put("datasetId", datasetId);
        destination.put("tableId", tableId);
        load.put("sourceFormat", "NEWLINE_DELIMITED_JSON");
        load.put("writeDisposition", "WRITE_TRUNCATE");
        load.put("createDisposition", "CREATE_IF_NEEDED");
        load.putObject("schema").set("fields", schemaFields);
        putJobReference(job);

        String boundary = "warehouse_" + UUID.randomUUID();
        String body = restClient.post()
                .uri(apiRoot + "/upload/bigquery/v2/projects/{projectId}/jobs?uploadType=multipart", projectId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken())
                .contentType(MediaType.parseMediaType("multipart/related; boundary=" + boundary))
                .body(multipartRelated(boundary, job.toString(), ndjson))
                .retrieve()
                .body(String.class);
        return JobSubmission.from(readJson(body));
    }

    /** 1부 = 작업 설정(JSON), 2부 = 적재 데이터 — BigQuery 멀티파트 업로드 형식. */
    static byte[] multipartRelated(String boundary, String metadataJson, String data) {
        String payload = "--" + boundary + "\r\n"
                + "Content-Type: application/json; charset=UTF-8\r\n\r\n"
                + metadataJson + "\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n"
                + data + "\r\n"
                + "--" + boundary + "--\r\n";
        return payload.getBytes(StandardCharsets.UTF_8);
    }

    private void putJobReference(ObjectNode job) {
        ObjectNode reference = job.putObject("jobReference");
        reference.put("projectId", projectId);
        reference.put("location", location);
    }

    private static JsonNode readJson(String json) {
        try {
            return MAPPER.readTree(json == null ? "" : json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("invalid BigQuery response", e);
        }
    }

    /** 제출 결과. {@code error} 가 있으면 BigQuery 가 작업을 곧바로 거절한 것이다. */
    public record JobSubmission(String jobId, String state, String error) {

        public boolean failed() {
            return error != null;
        }

        static JobSubmission from(JsonNode job) {
            String jobId = job.path("jobReference").path("jobId").asText(null);
            JsonNode status = job.path("status");
            String state = status.path("state").asText(null);
            JsonNode errorResult = status.path("errorResult");
            String error = (errorResult.isMissingNode() || errorResult.isNull())
                    ? null
                    : errorResult.path("reason").asText("") + ": " + errorResult.path("message").asText("");
            return new JobSubmission(jobId, state, error);
        }
    }
}
