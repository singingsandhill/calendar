package me.singingsandhill.calendar.datedate.presentation.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import me.singingsandhill.calendar.datedate.application.service.LocationService;
import me.singingsandhill.calendar.datedate.application.service.MenuService;
import me.singingsandhill.calendar.datedate.application.service.ScheduleService;
import me.singingsandhill.calendar.datedate.application.service.TimeSlotService;
import me.singingsandhill.calendar.datedate.application.service.UserActivityService;
import me.singingsandhill.calendar.datedate.domain.activity.ActivityType;
import me.singingsandhill.calendar.datedate.domain.location.Location;
import me.singingsandhill.calendar.datedate.domain.menu.Menu;
import me.singingsandhill.calendar.datedate.domain.schedule.Schedule;
import me.singingsandhill.calendar.datedate.domain.timeslot.TimeSlot;
import me.singingsandhill.calendar.datedate.presentation.dto.request.ScheduleCreateRequest;
import me.singingsandhill.calendar.datedate.presentation.dto.request.ScheduleUpdateRequest;
import me.singingsandhill.calendar.datedate.presentation.dto.response.ScheduleDetailResponse;
import me.singingsandhill.calendar.datedate.presentation.dto.response.ScheduleResponse;
import me.singingsandhill.calendar.datedate.presentation.support.AuthenticatedUsers;

@RestController
@RequestMapping("/api/owners/{ownerId}/schedules")
public class ScheduleApiController {

    private final ScheduleService scheduleService;
    private final LocationService locationService;
    private final MenuService menuService;
    private final TimeSlotService timeSlotService;
    private final UserActivityService userActivityService;

    public ScheduleApiController(ScheduleService scheduleService, LocationService locationService,
                                  MenuService menuService, TimeSlotService timeSlotService,
                                  UserActivityService userActivityService) {
        this.scheduleService = scheduleService;
        this.locationService = locationService;
        this.menuService = menuService;
        this.timeSlotService = timeSlotService;
        this.userActivityService = userActivityService;
    }

    @GetMapping("/{year}/{month}")
    public ResponseEntity<ScheduleDetailResponse> getSchedule(
            @PathVariable String ownerId,
            @PathVariable int year,
            @PathVariable int month) {
        Schedule schedule = scheduleService.getScheduleByOwnerAndYearMonth(ownerId, year, month);
        List<Location> locations = locationService.getLocationsByScheduleId(schedule.getId());
        List<Menu> menus = menuService.getMenusByScheduleId(schedule.getId());
        List<TimeSlot> timeSlots = timeSlotService.getTimeSlotsByScheduleId(schedule.getId());
        return ResponseEntity.ok(ScheduleDetailResponse.from(schedule, locations, menus, timeSlots));
    }

    @PostMapping
    public ResponseEntity<ScheduleResponse> createSchedule(
            @PathVariable String ownerId,
            @Valid @RequestBody ScheduleCreateRequest request,
            Authentication authentication) {
        Schedule schedule = scheduleService.createSchedule(
                ownerId,
                request.year(),
                request.month(),
                request.weeks()
        );
        AuthenticatedUsers.currentUserId(authentication).ifPresent(userId ->
                userActivityService.record(userId, ActivityType.SCHEDULE_CREATED,
                        schedule.getId(), schedule.getId(), ownerId));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ScheduleResponse.from(schedule));
    }

    @DeleteMapping("/{year}/{month}")
    public ResponseEntity<Void> deleteSchedule(
            @PathVariable String ownerId,
            @PathVariable int year,
            @PathVariable int month) {
        scheduleService.deleteSchedule(ownerId, year, month);
        return ResponseEntity.noContent().build();
    }

    /** 삭제한 지 30일이 안 된 일정을 되돌린다 (ADR datedate/domain/0018). 삭제와 같은 링크 공개 모델이라 인증이 없다. */
    @PostMapping("/deleted/{scheduleId}/restore")
    public ResponseEntity<Void> restoreSchedule(
            @PathVariable String ownerId,
            @PathVariable Long scheduleId) {
        scheduleService.restoreSchedule(ownerId, scheduleId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{year}/{month}")
    public ResponseEntity<ScheduleResponse> updateSchedule(
            @PathVariable String ownerId,
            @PathVariable int year,
            @PathVariable int month,
            @Valid @RequestBody ScheduleUpdateRequest request) {
        Schedule schedule = scheduleService.updateSchedule(ownerId, year, month, request.weeks(), request.description());
        return ResponseEntity.ok(ScheduleResponse.from(schedule));
    }
}
