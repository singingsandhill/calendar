package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 웨어하우스 정기 작업 (ADR common/analytics/0001·0002). {@code warehouse.enabled=true} 일 때만 빈 등록.
 *
 * <ul>
 *   <li>매일 04:40 KST — 일정 단위 집계 스냅샷을 {@code schedule_snapshot_YYYYMMDD} 로 적재
 *       (주식 LIVE 창 09:20~11:20·IndexNow 03:30 과 겹치지 않는 시각).</li>
 *   <li>매주 월 12:40 KST — {@code warehouse/mart-refresh.sql} 로 GA4 일 요약 마트를 다시 만들어
 *       샌드박스 59일 만료 시계를 리셋 (GA4 전일 export 가 보통 오전에 도착한 뒤).</li>
 * </ul>
 */
@Component
@ConditionalOnProperty(name = "warehouse.enabled", havingValue = "true")
public class WarehouseScheduler {

    private final WarehouseExportService exportService;

    public WarehouseScheduler(WarehouseExportService exportService) {
        this.exportService = exportService;
    }

    @Scheduled(cron = "0 40 4 * * *", zone = "Asia/Seoul")
    public void exportScheduleSnapshotDaily() {
        exportService.exportScheduleSnapshot();
    }

    @Scheduled(cron = "0 40 12 * * MON", zone = "Asia/Seoul")
    public void refreshMartWeekly() {
        exportService.refreshMart();
    }
}
