package me.singingsandhill.calendar.trading.presentation.api;

import me.singingsandhill.calendar.trading.application.service.TrendDashboardService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 일봉 추세 전략 대시보드 조회 API (ADR stock/observability/0006) — 읽기 전용.
 */
@RestController
@RequestMapping("/api/trading/trend")
public class TrendApiController {

    private final TrendDashboardService service;

    public TrendApiController(TrendDashboardService service) {
        this.service = service;
    }

    /** 이동평균 몫별 판정·보유, 봇 자본과 계좌 분리, PAPER 검증 진행. 잔고 조회가 들어가므로 1분 간격 이상으로 부른다. */
    @GetMapping("/status")
    public ResponseEntity<TrendDashboardService.Status> status() {
        return ResponseEntity.ok(service.status());
    }

    /** 일봉 + 이동평균 선 + 매수·매도 표시. */
    @GetMapping("/chart")
    public ResponseEntity<TrendDashboardService.Chart> chart(@RequestParam(defaultValue = "120") int days) {
        return ResponseEntity.ok(service.chart(days));
    }

    /** PAPER 시작일 이후 성과 요약·누적 곡선, 그냥 들고 있었을 때(%), 비중 추이(%). */
    @GetMapping("/performance")
    public ResponseEntity<TrendDashboardService.Performance> performance() {
        return ResponseEntity.ok(service.performance());
    }
}
