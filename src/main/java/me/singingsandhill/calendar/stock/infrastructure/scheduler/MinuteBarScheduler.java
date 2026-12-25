package me.singingsandhill.calendar.stock.infrastructure.scheduler;

import me.singingsandhill.calendar.stock.application.bar.MinuteBarJobService;
import me.singingsandhill.calendar.stock.application.observability.TradeEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.Closeable;
import java.time.Clock;
import java.time.LocalDate;

/**
 * 장 마감 후 1분봉 수집 (15:40, ADR stock/observability/0005).
 *
 * 매매 루프(09:20~11:20)·일일 리포트(11:40)와 겹치지 않는 시각이다. 봇 실행 여부와 무관하게 {@code stock.bars.enabled}
 * 로만 켜고 끈다 — 봇이 멈춘 날의 데이터도 리플레이에 필요하다.
 */
@Component
public class MinuteBarScheduler {

    private static final Logger log = LoggerFactory.getLogger(MinuteBarScheduler.class);

    private final MinuteBarJobService jobService;
    private final Clock clock;

    public MinuteBarScheduler(MinuteBarJobService jobService, Clock clock) {
        this.jobService = jobService;
        this.clock = clock;
    }

    @Scheduled(cron = "0 40 15 * * MON-FRI", zone = "Asia/Seoul")
    public void collectDailyBars() {
        if (!jobService.isTradingDay(LocalDate.now(clock))) {
            return;
        }
        try (Closeable ignored = TradeEvents.phase("MINUTE_BARS")) {
            jobService.runDaily();
        } catch (Exception e) {
            log.error("분봉 수집 실패: {}", e.getMessage(), e);
        }
    }
}
