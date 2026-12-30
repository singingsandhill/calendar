package me.singingsandhill.calendar.stock.presentation.api;

import me.singingsandhill.calendar.stock.application.service.StockPerformanceService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * 주식 봇 성과 읽기 API (ADR stock/observability/0006). {@code /api/stock/**} 전체가 ROLE_ADMIN.
 *
 * <ul>
 *   <li>GET /api/stock/performance?from=&amp;to= — 기본은 현행 규칙 적용일부터 오늘까지. 성과 요약·누적 곡선·채택 기준 진척.</li>
 *   <li>GET /api/stock/performance/last-day — 오늘 이전(포함) 마지막 거래일 요약.</li>
 *   <li>GET /api/stock/performance/trades.csv?from=&amp;to= — 거래 목록 CSV(한국 시각, 종목명·MFE/MAE·비용·규칙).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/stock/performance")
public class StockPerformanceApiController {

    private static final int MAX_DAYS = 400;

    private final StockPerformanceService service;
    private final Clock clock;

    public StockPerformanceApiController(StockPerformanceService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @GetMapping
    public ResponseEntity<?> performance(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (from != null && to != null && (from.isAfter(to) || from.plusDays(MAX_DAYS).isBefore(to))) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", "기간은 " + MAX_DAYS + "일 이내"));
        }
        return ResponseEntity.ok(service.performance(from, to));
    }

    @GetMapping("/last-day")
    public ResponseEntity<StockPerformanceService.DaySummary> lastDay() {
        StockPerformanceService.DaySummary s = service.lastTradingDay(LocalDate.now(clock));
        return s == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(s);
    }

    @GetMapping(value = "/trades.csv")
    public ResponseEntity<byte[]> tradesCsv(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (from.isAfter(to) || from.plusDays(MAX_DAYS).isBefore(to)) {
            return ResponseEntity.badRequest().build();
        }
        List<StockPerformanceService.TradeRow> rows = service.trades(from, to);
        StringBuilder sb = new StringBuilder("\uFEFF");   // 엑셀이 UTF-8 로 열도록
        sb.append("trading_date,stock_code,stock_name,status,entered_at_kst,closed_at_kst,entry_price,quantity,")
            .append("avg_exit_price,realized_pnl,realized_pnl_pct,cost,mfe_pct,mae_pct,close_reason,rule\n");
        for (StockPerformanceService.TradeRow r : rows) {
            sb.append(String.join(",", List.of(
                csv(r.tradingDate()), csv(r.stockCode()), csv(r.stockName()), csv(r.status()),
                csv(r.enteredAt()), csv(r.closedAt()), csv(r.entryPrice()), csv(r.quantity()),
                csv(r.exitPrice()), csv(r.realizedPnl()), csv(r.realizedPnlPercent()), csv(r.cost()),
                csv(r.mfePercent()), csv(r.maePercent()), csv(r.closeReason()), csv(r.rule())))).append('\n');
        }
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"stock-trades-" + from + "_" + to + ".csv\"")
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
            .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    static String csv(Object v) {
        if (v == null) {
            return "";
        }
        String s = Objects.toString(v);
        if (s.isEmpty()) {
            return "";
        }
        // 수식 주입 방지 + 쉼표·따옴표 이스케이프
        if ("=+-@".indexOf(s.charAt(0)) >= 0 && !s.matches("-?[0-9.]+")) {
            s = "'" + s;
        }
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
