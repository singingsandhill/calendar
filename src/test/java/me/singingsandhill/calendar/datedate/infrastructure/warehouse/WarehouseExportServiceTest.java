package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

/** 스냅샷 적재·마트 갱신 오케스트레이션 — 테이블 이름, NDJSON 형식, fail-soft (ADR common/analytics/0001·0002). */
class WarehouseExportServiceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** 2026-11-30 04:40 KST = 2026-11-29 19:40 UTC — 테이블 날짜는 KST 기준이어야 한다. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T19:40:00Z"), ZoneId.of("Asia/Seoul"));

    private ScheduleSnapshotReader reader;
    private BigQueryRestClient bigQuery;
    private WarehouseExportService service;

    @BeforeEach
    void setUp() {
        reader = mock(ScheduleSnapshotReader.class);
        bigQuery = mock(BigQueryRestClient.class);
        WarehouseProperties properties = new WarehouseProperties(
                true, "datedate-analytics", "asia-northeast3", "datedate_mart", "/secrets/sa.json");
        service = new WarehouseExportService(reader, bigQuery, properties, CLOCK);
    }

    @Test
    @DisplayName("KST 날짜 테이블(schedule_snapshot_20261130)에 snake_case NDJSON 을 적재한다")
    void exportsKstDatedTableAsNdjson() throws Exception {
        when(reader.readAll()).thenReturn(List.of(row(7L, LocalDateTime.of(2026, 11, 2, 9, 30, 0))));
        when(bigQuery.loadNewlineDelimitedJson(anyString(), anyString(), any(), anyString()))
                .thenReturn(new BigQueryRestClient.JobSubmission("job_1", "PENDING", null));

        int rows = service.exportScheduleSnapshot();

        assertThat(rows).isEqualTo(1);
        ArgumentCaptor<String> ndjson = ArgumentCaptor.forClass(String.class);
        verify(bigQuery).loadNewlineDelimitedJson(eq("datedate_mart"), eq("schedule_snapshot_20261130"),
                any(ArrayNode.class), ndjson.capture());
        String[] lines = ndjson.getValue().split("\n");
        assertThat(lines).hasSize(1);
        JsonNode line = MAPPER.readTree(lines[0]);
        assertThat(line.path("snapshot_date").asText()).isEqualTo("2026-11-30");
        assertThat(line.path("schedule_id").asLong()).isEqualTo(7L);
        // 초가 0 이어도 HH:mm:ss 를 유지해야 BigQuery DATETIME 으로 적재된다
        assertThat(line.path("created_at").asText()).isEqualTo("2026-11-02T09:30:00.000000");
        assertThat(line.path("last_participant_update").isNull()).isTrue();
        assertThat(line.path("participants_with_selection").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("스키마 필드 이름과 NDJSON 키가 정확히 같다")
    void schemaMatchesNdjsonKeys() throws Exception {
        JsonNode line = MAPPER.readTree(WarehouseExportService.toNdjson(
                List.of(row(1L, LocalDateTime.of(2026, 1, 1, 0, 0))), LocalDate.of(2026, 1, 1)).trim());
        List<String> schemaNames = new java.util.ArrayList<>();
        WarehouseExportService.snapshotSchema().forEach(f -> schemaNames.add(f.path("name").asText()));
        List<String> keys = new java.util.ArrayList<>();
        line.fieldNames().forEachRemaining(keys::add);

        assertThat(keys).containsExactlyInAnyOrderElementsOf(schemaNames);
    }

    @Test
    @DisplayName("일정이 없으면 적재 작업을 만들지 않는다")
    void skipsLoadWhenNoSchedules() {
        when(reader.readAll()).thenReturn(List.of());

        assertThat(service.exportScheduleSnapshot()).isZero();
        verify(bigQuery, never()).loadNewlineDelimitedJson(anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("읽기·토큰·HTTP 어디서 실패해도 throw 하지 않고 -1 (fail-soft)")
    void failSoftOnException() {
        when(reader.readAll()).thenReturn(List.of(row(1L, LocalDateTime.of(2026, 1, 1, 0, 0))));
        when(bigQuery.loadNewlineDelimitedJson(anyString(), anyString(), any(), anyString()))
                .thenThrow(new IllegalStateException("warehouse.credentials-file is not set"));

        assertThat(service.exportScheduleSnapshot()).isEqualTo(-1);
    }

    @Test
    @DisplayName("BigQuery 가 적재를 곧바로 거절하면 -1")
    void rejectedLoadReturnsMinusOne() {
        when(reader.readAll()).thenReturn(List.of(row(1L, LocalDateTime.of(2026, 1, 1, 0, 0))));
        when(bigQuery.loadNewlineDelimitedJson(anyString(), anyString(), any(), anyString()))
                .thenReturn(new BigQueryRestClient.JobSubmission("job_x", "DONE", "billingNotEnabled: x"));

        assertThat(service.exportScheduleSnapshot()).isEqualTo(-1);
    }

    @Test
    @DisplayName("refreshMart — classpath 의 mart-refresh.sql 을 그대로 스크립트 작업으로 제출한다")
    void refreshMartSubmitsClasspathScript() {
        when(bigQuery.submitQuery(anyString()))
                .thenReturn(new BigQueryRestClient.JobSubmission("job_m", "RUNNING", null));

        assertThat(service.refreshMart()).isTrue();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(bigQuery).submitQuery(sql.capture());
        assertThat(sql.getValue())
                .contains("CREATE OR REPLACE TABLE `datedate-analytics.datedate_mart.daily_events`")
                .contains("CREATE OR REPLACE TABLE `datedate-analytics.datedate_mart.daily_sessions`");
    }

    @Test
    @DisplayName("refreshMart — 제출 실패는 false, 예외도 삼킨다")
    void refreshMartFailSoft() {
        when(bigQuery.submitQuery(anyString())).thenThrow(new IllegalStateException("boom"));

        assertThat(service.refreshMart()).isFalse();
    }

    private static ScheduleSnapshotRow row(long id, LocalDateTime createdAt) {
        return new ScheduleSnapshotRow(id, "hash", 2026, 11, 7, createdAt, false,
                2, 1, null, 0, 0, 0, 0, 0, 0);
    }
}
