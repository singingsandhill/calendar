package me.singingsandhill.calendar.datedate.infrastructure.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import me.singingsandhill.calendar.datedate.application.service.ScheduleService;

/** 보관 기간(30일)이 지난 삭제 일정을 매일 04:20 KST 에 영구 삭제한다 (ADR datedate/domain/0018). */
@Component
public class DeletedScheduleCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(DeletedScheduleCleanupScheduler.class);

    private final ScheduleService scheduleService;

    public DeletedScheduleCleanupScheduler(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @Scheduled(cron = "0 20 4 * * *", zone = "Asia/Seoul")
    public void purgeExpiredDaily() {
        int purged = scheduleService.purgeExpiredSchedules();
        if (purged > 0) {
            log.info("Purged {} deleted schedules past retention", purged);
        }
    }
}
