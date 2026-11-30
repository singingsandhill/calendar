package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * 도메인 스냅샷 적재 + GA4 요약 마트 갱신 (ADR common/analytics/0001·0002).
 *
 * <p>fail-soft: 어떤 실패도 throw 하지 않고 WARN 로그만 남긴다 — 공용 스케줄러 풀(트레이딩·주식 루프와 공유)과
 * 본 서비스 동작에 영향을 주지 않는다 ({@code IndexNowService} 와 같은 정책).
 */
public class WarehouseExportService {

    static final String SNAPSHOT_TABLE_PREFIX = "schedule_snapshot_";
    static final String MART_REFRESH_SQL = "warehouse/mart-refresh.sql";
    /** BigQuery DATETIME 형식 — {@code LocalDateTime#toString} 은 초가 0 이면 초를 빼먹어 쓰지 않는다. */
    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSS");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Logger log = LoggerFactory.getLogger(WarehouseExportService.class);

    private final ScheduleSnapshotReader reader;
    private final BigQueryRestClient bigQuery;
    private final WarehouseProperties properties;
    private final Clock clock;

    public WarehouseExportService(ScheduleSnapshotReader reader, BigQueryRestClient bigQuery,
                                  WarehouseProperties properties, Clock clock) {
        this.reader = reader;
        this.bigQuery = bigQuery;
        this.properties = properties;
        this.clock = clock;
    }

    /** 오늘(KST) 날짜 테이블로 스냅샷을 적재한다. 제출한 행 수, 실패하면 -1. */
    public int exportScheduleSnapshot() {
        LocalDate today = LocalDate.now(clock);
        String table = SNAPSHOT_TABLE_PREFIX + today.format(DateTimeFormatter.BASIC_ISO_DATE);
        try {
            List<ScheduleSnapshotRow> rows = reader.readAll();
            if (rows.isEmpty()) {
                log.info("Warehouse: no schedules, snapshot {} skipped", table);
                return 0;
            }
            BigQueryRestClient.JobSubmission job = bigQuery.loadNewlineDelimitedJson(
                    properties.dataset(), table, snapshotSchema(), toNdjson(rows, today));
            if (job.failed()) {
                log.warn("Warehouse: snapshot load rejected table={} job={} error={}", table, job.jobId(), job.error());
                return -1;
            }
            log.info("Warehouse: snapshot load submitted table={} rows={} job={} state={}",
                    table, rows.size(), job.jobId(), job.state());
            return rows.size();
        } catch (Exception e) {
            log.warn("Warehouse: snapshot export failed table={} — {}", table, e.toString());
            return -1;
        }
    }

    /** {@code warehouse/mart-refresh.sql} 스크립트를 제출한다. 제출이 받아들여지면 true. */
    public boolean refreshMart() {
        try {
            String sql;
            try (InputStream in = new ClassPathResource(MART_REFRESH_SQL).getInputStream()) {
                sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            BigQueryRestClient.JobSubmission job = bigQuery.submitQuery(sql);
            if (job.failed()) {
                log.warn("Warehouse: mart refresh rejected job={} error={}", job.jobId(), job.error());
                return false;
            }
            log.info("Warehouse: mart refresh submitted job={} state={}", job.jobId(), job.state());
            return true;
        } catch (IOException | RuntimeException e) {
            log.warn("Warehouse: mart refresh failed — {}", e.toString());
            return false;
        }
    }

    static String toNdjson(List<ScheduleSnapshotRow> rows, LocalDate snapshotDate) {
        StringBuilder sb = new StringBuilder();
        for (ScheduleSnapshotRow r : rows) {
            ObjectNode o = MAPPER.createObjectNode();
            o.put("snapshot_date", snapshotDate.toString());
            o.put("schedule_id", r.scheduleId());
            o.put("owner_id_hash", r.ownerIdHash());
            o.put("year", r.year());
            o.put("month", r.month());
            o.put("weeks", r.weeks());
            o.put("created_at", datetime(r.createdAt()));
            o.put("has_description", r.hasDescription());
            o.put("participant_count", r.participantCount());
            o.put("participants_with_selection", r.participantsWithSelection());
            o.put("last_participant_update", datetime(r.lastParticipantUpdate()));
            o.put("location_count", r.locationCount());
            o.put("location_vote_count", r.locationVoteCount());
            o.put("menu_count", r.menuCount());
            o.put("menu_vote_count", r.menuVoteCount());
            o.put("time_slot_count", r.timeSlotCount());
            o.put("time_slot_vote_count", r.timeSlotVoteCount());
            sb.append(o).append('\n');
        }
        return sb.toString();
    }

    static ArrayNode snapshotSchema() {
        ArrayNode fields = MAPPER.createArrayNode();
        field(fields, "snapshot_date", "DATE", "REQUIRED");
        field(fields, "schedule_id", "INTEGER", "REQUIRED");
        field(fields, "owner_id_hash", "STRING", "NULLABLE");
        field(fields, "year", "INTEGER", "REQUIRED");
        field(fields, "month", "INTEGER", "REQUIRED");
        field(fields, "weeks", "INTEGER", "REQUIRED");
        field(fields, "created_at", "DATETIME", "NULLABLE");
        field(fields, "has_description", "BOOLEAN", "REQUIRED");
        field(fields, "participant_count", "INTEGER", "REQUIRED");
        field(fields, "participants_with_selection", "INTEGER", "REQUIRED");
        field(fields, "last_participant_update", "DATETIME", "NULLABLE");
        field(fields, "location_count", "INTEGER", "REQUIRED");
        field(fields, "location_vote_count", "INTEGER", "REQUIRED");
        field(fields, "menu_count", "INTEGER", "REQUIRED");
        field(fields, "menu_vote_count", "INTEGER", "REQUIRED");
        field(fields, "time_slot_count", "INTEGER", "REQUIRED");
        field(fields, "time_slot_vote_count", "INTEGER", "REQUIRED");
        return fields;
    }

    private static void field(ArrayNode fields, String name, String type, String mode) {
        ObjectNode f = fields.addObject();
        f.put("name", name);
        f.put("type", type);
        f.put("mode", mode);
    }

    private static String datetime(LocalDateTime value) {
        return value == null ? null : value.format(DATETIME);
    }
}
