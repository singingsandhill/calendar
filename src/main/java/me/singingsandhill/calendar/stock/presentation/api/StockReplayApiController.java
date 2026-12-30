package me.singingsandhill.calendar.stock.presentation.api;

import me.singingsandhill.calendar.stock.application.replay.StockReplayService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/**
 * GET /api/stock/replay?from=&amp;to= — 수집된 분봉으로 현행 설정을 다시 돌린 결과 (ADR stock/observability/0006).
 * 읽기 전용이며 주문·DB 쓰기가 없다. 기간 최대 180일, 동시에 1건(겹치면 409). {@code /api/stock/**} 는 ROLE_ADMIN.
 */
@RestController
@RequestMapping("/api/stock/replay")
public class StockReplayApiController {

    private final StockReplayService service;

    public StockReplayApiController(StockReplayService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<?> replay(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        try {
            return ResponseEntity.ok(service.replay(from, to));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
        }
    }
}
