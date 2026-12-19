package me.singingsandhill.calendar.datedate.presentation.controller;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import me.singingsandhill.calendar.common.presentation.LocaleLinks;
import me.singingsandhill.calendar.datedate.application.service.LocationService;
import me.singingsandhill.calendar.datedate.application.service.MenuService;
import me.singingsandhill.calendar.datedate.application.service.ScheduleService;
import me.singingsandhill.calendar.datedate.application.service.SeoService;
import me.singingsandhill.calendar.datedate.application.service.TimeSlotService;
import me.singingsandhill.calendar.datedate.domain.location.Location;
import me.singingsandhill.calendar.datedate.domain.menu.Menu;
import me.singingsandhill.calendar.datedate.domain.schedule.Schedule;
import me.singingsandhill.calendar.datedate.domain.timeslot.TimeSlot;
import me.singingsandhill.calendar.datedate.presentation.dto.response.ScheduleDetailResponse;

@Controller
public class ScheduleController {

    private final ScheduleService scheduleService;
    private final LocationService locationService;
    private final MenuService menuService;
    private final TimeSlotService timeSlotService;
    private final SeoService seoService;
    private final LocaleLinks localeLinks;
    /** 카카오톡 공유용 JavaScript 키. 비어 있으면 공유 버튼·SDK 를 렌더하지 않는다. */
    private final String kakaoJavascriptKey;

    public ScheduleController(ScheduleService scheduleService,
                               LocationService locationService, MenuService menuService,
                               TimeSlotService timeSlotService,
                               SeoService seoService,
                               LocaleLinks localeLinks,
                               @Value("${kakao.share.javascript-key:}") String kakaoJavascriptKey) {
        this.scheduleService = scheduleService;
        this.locationService = locationService;
        this.menuService = menuService;
        this.timeSlotService = timeSlotService;
        this.seoService = seoService;
        this.localeLinks = localeLinks;
        this.kakaoJavascriptKey = kakaoJavascriptKey == null ? "" : kakaoJavascriptKey.trim();
    }

    @GetMapping("/{ownerId}/{year:\\d{4}}/{month:\\d{1,2}}")
    public String viewSchedule(
            @PathVariable String ownerId,
            @PathVariable int year,
            @PathVariable int month,
            Locale locale,
            Model model) {

        if (year < 2024 || year > 2100 || month < 1 || month > 12) {
            return localeLinks.redirect("/");
        }

        Optional<Schedule> scheduleOpt = scheduleService.findScheduleByOwnerAndYearMonth(ownerId, year, month);

        model.addAttribute("ownerId", ownerId);
        model.addAttribute("year", year);
        model.addAttribute("month", month);
        model.addAttribute("yearMonthLabel", formatYearMonth(year, month, locale));
        if (scheduleOpt.isEmpty()) {
            model.addAttribute("seo", seoService.getScheduleSeo(ownerId, year, month));
            model.addAttribute("needsCreation", true);
            return "schedule/create";
        }

        Schedule schedule = scheduleOpt.get();
        // 카톡 미리보기 설명에 일정 설명을 쓴다 — 링크를 받은 사람이 어떤 모임인지 바로 안다
        model.addAttribute("seo", seoService.getScheduleSeo(ownerId, year, month, schedule.getDescription()));
        model.addAttribute("kakaoJavascriptKey", kakaoJavascriptKey);
        List<Location> locations = locationService.getLocationsByScheduleId(schedule.getId());
        List<Menu> menus = menuService.getMenusByScheduleId(schedule.getId());
        List<TimeSlot> timeSlots = timeSlotService.getTimeSlotsByScheduleId(schedule.getId());
        model.addAttribute("schedule", ScheduleDetailResponse.from(schedule, locations, menus, timeSlots));

        return "schedule/view";
    }

    private String formatYearMonth(int year, int month, Locale locale) {
        if ("en".equals(locale.getLanguage())) {
            return YearMonth.of(year, month)
                    .format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
        }
        return year + "년 " + month + "월";
    }
}
