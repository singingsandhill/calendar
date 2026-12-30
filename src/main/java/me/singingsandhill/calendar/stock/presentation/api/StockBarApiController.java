package me.singingsandhill.calendar.stock.presentation.api;

import me.singingsandhill.calendar.stock.application.bar.MinuteBarJobService;
import me.singingsandhill.calendar.stock.domain.bar.BarFetchLog;
import me.singingsandhill.calendar.stock.domain.bar.BarFetchStatus;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarRepository;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 분봉 수집 관리자 API (ADR stock/observability/0005). {@code /api/stock/**} 전체가 ROLE_ADMIN.
 *
 * <ul>
 *   <li>POST /api/stock/bars/backfill?from=2026-08-31&amp;to=2026-12-24 — 백필 시작(비동기). 장중·중복 실행은 409.</li>
 *   <li>GET  /api/stock/bars/status — 진행 상황.</li>
 *   <li>GET  /api/stock/bars/coverage?from=&amp;to= — 날짜별 장부 상태 건수.</li>
 *   <li>GET  /api/stock/bars/day?date=&amp;code= — 한 종목 하루 1분봉 (거래별 차트, ADR stock/observability/0006).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/stock/bars")
public class StockBarApiController {

    private final MinuteBarJobService jobService;
    private final MinuteBarRepository repository;

    public StockBarApiController(MinuteBarJobService jobService, MinuteBarRepository repository) {
        this.jobService = jobService;
        this.repository = repository;
    }

    @PostMapping("/backfill")
    public ResponseEntity<?> backfill(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        try {
            return ResponseEntity.accepted().body(jobService.startBackfill(from, to));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/status")
    public MinuteBarJobService.JobStatus status() {
        return jobService.getStatus();
    }

    @GetMapping("/coverage")
    public Map<LocalDate, Map<BarFetchStatus, Integer>> coverage(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        List<BarFetchLog> logs = repository.findFetchLogs(from, to);
        Map<LocalDate, Map<BarFetchStatus, Integer>> byDate = new TreeMap<>();
        for (BarFetchLog l : logs) {
            byDate.computeIfAbsent(l.tradeDate(), d -> new EnumMap<>(BarFetchStatus.class))
                .merge(l.status(), 1, Integer::sum);
        }
        return byDate;
    }

    /** 한 종목 하루 1분봉. time 은 "HH:mm" 한국 시각. 수집 전이면 빈 목록. */
    @GetMapping("/day")
    public List<DayBar> day(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam String code) {
        return repository.findByDate(date).stream()
            .filter(b -> b.stockCode().equals(code))
            .map(b -> new DayBar(b.time().toString(), b.open(), b.high(), b.low(), b.close(), b.volume()))
            .toList();
    }

    public record DayBar(String time, int open, int high, int low, int close, long volume) {}
}
