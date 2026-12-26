package me.singingsandhill.calendar.datedate.presentation.controller;

import java.time.Clock;
import java.time.Year;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import me.singingsandhill.calendar.datedate.application.service.SeoService;
import me.singingsandhill.calendar.datedate.domain.tool.KoreanPublicHolidays;

/**
 * /tools 날짜·모임 유틸리티 허브 및 4종 실용 도구 컨트롤러 (ADR common/seo/0020).
 *
 * <p>모든 도구는 무로그인·클라이언트 즉시 계산 + 서버 렌더링 설명·FAQ 를 함께 제공하며,
 * 한국어 단독 색인(EN {@code noindex, follow}) 정책을 따른다.
 */
@Controller
@RequestMapping("/tools")
public class ToolsController {

    private final SeoService seoService;
    private final Clock clock;

    public ToolsController(SeoService seoService, Clock clock) {
        this.seoService = seoService;
        this.clock = clock;
    }

    @GetMapping
    public String index(Model model) {
        model.addAttribute("seo", seoService.getToolsIndexSeo());
        return "tools/index";
    }

    @GetMapping("/date-diff")
    public String dateDiff(Model model) {
        model.addAttribute("seo", seoService.getDateDiffSeo());
        model.addAttribute("koreanHolidays", KoreanPublicHolidays.isoDates());
        return "tools/date-diff";
    }

    @GetMapping("/korean-holidays")
    public String koreanHolidays(Model model) {
        model.addAttribute("seo", seoService.getKoreanHolidaysSeo());
        model.addAttribute("defaultYear", Math.clamp(Year.now(clock).getValue(),
                KoreanPublicHolidays.MIN_YEAR, KoreanPublicHolidays.MAX_YEAR));
        model.addAttribute("holidays2026", KoreanPublicHolidays.entriesForYear(2026));
        model.addAttribute("holidays2027", KoreanPublicHolidays.entriesForYear(2027));
        model.addAttribute("holidays2025", KoreanPublicHolidays.entriesForYear(2025));
        model.addAttribute("breaks2026", KoreanPublicHolidays.goldenBreaksForYear(2026));
        model.addAttribute("breaks2027", KoreanPublicHolidays.goldenBreaksForYear(2027));
        model.addAttribute("breaks2025", KoreanPublicHolidays.goldenBreaksForYear(2025));
        model.addAttribute("allHolidays", KoreanPublicHolidays.allEntries());
        return "tools/korean-holidays";
    }

    @GetMapping("/d-day")
    public String dDay(Model model) {
        model.addAttribute("seo", seoService.getDDaySeo());
        return "tools/d-day";
    }

    @GetMapping("/split-bill")
    public String splitBill(Model model) {
        model.addAttribute("seo", seoService.getSplitBillSeo());
        return "tools/split-bill";
    }
}
