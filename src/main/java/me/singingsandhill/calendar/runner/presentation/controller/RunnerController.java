package me.singingsandhill.calendar.runner.presentation.controller;

import jakarta.validation.Valid;
import me.singingsandhill.calendar.runner.application.service.AttendanceService;
import me.singingsandhill.calendar.runner.application.service.RunService;
import me.singingsandhill.calendar.runner.domain.Attendance;
import me.singingsandhill.calendar.runner.domain.AttendanceRankingDto;
import me.singingsandhill.calendar.runner.domain.DistanceRankingDto;
import me.singingsandhill.calendar.runner.domain.MemberAttendanceStatsDto;
import me.singingsandhill.calendar.runner.domain.Run;
import me.singingsandhill.calendar.runner.domain.RunCategory;
import me.singingsandhill.calendar.common.presentation.LocaleLinks;
import me.singingsandhill.calendar.common.presentation.dto.SeoMetadata;
import me.singingsandhill.calendar.runner.presentation.dto.request.RunCreateRequest;
import me.singingsandhill.calendar.runner.presentation.dto.response.AttendanceResponse;
import me.singingsandhill.calendar.runner.presentation.dto.response.AttendanceWithRunResponse;
import me.singingsandhill.calendar.runner.presentation.dto.response.MemberStatsResponse;
import me.singingsandhill.calendar.runner.presentation.dto.response.RunResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/runners")
public class RunnerController {

    private static final String KEYWORDS = "97runners, 97 runners, 1997Runners, 1997runners, 97러너스, 1997러너스, 띠런, 97띠런, 러닝 크루, 러닝, 러닝 동호회, 달리기, 마라톤, 출석체크, 러닝 모임";

    private final String baseUrl;
    private final String ogImage;
    private final RunService runService;
    private final AttendanceService attendanceService;
    private final LocaleLinks localeLinks;

    public RunnerController(
            @Value("${app.base-url:https://datedate.site}") String baseUrl,
            RunService runService,
            AttendanceService attendanceService,
            LocaleLinks localeLinks) {
        this.baseUrl = baseUrl;
        this.ogImage = baseUrl + "/image/crew_logo.png";
        this.runService = runService;
        this.attendanceService = attendanceService;
        this.localeLinks = localeLinks;
    }

    /** head fragment 가 러너 전용 매니페스트·홈 화면 아이콘을 쓰게 한다. */
    @ModelAttribute("runnersApp")
    public boolean runnersApp() {
        return true;
    }

    @GetMapping
    public String home(Model model) {
        List<AttendanceRankingDto> attendanceRankings = attendanceService.getTop10ByAttendanceCount();
        List<DistanceRankingDto> distanceRankings = attendanceService.getTop10ByTotalDistance();

        model.addAttribute("attendanceRankings", attendanceRankings);
        model.addAttribute("distanceRankings", distanceRankings);
        model.addAttribute("seo", SeoMetadata.builder()
                .title("97 Runners - 함께 달리는 즐거움")
                .description("97 Runners 러닝 크루 - 출석 체크, 거리 기록, 랭킹 확인. 함께 달리며 건강한 라이프스타일을 만들어갑니다.")
                .keywords(KEYWORDS)
                .robots("noindex, follow")
                .canonical(baseUrl + "/runners")
                .hreflangEnabled(false)
                .ogImage(ogImage)
                .ogImageWidth(1280)
                .ogImageHeight(720)
                .jsonLd("""
                    [{
                        "@context": "https://schema.org",
                        "@type": "SportsTeam",
                        "name": "97 Runners",
                        "sport": "Running",
                        "url": "%s/runners",
                        "description": "97년생 러닝 크루 - 함께 달리며 건강한 라이프스타일을 만들어갑니다.",
                        "memberOf": {
                            "@type": "SportsOrganization",
                            "name": "97 Runners"
                        }
                    },
                    {
                        "@context": "https://schema.org",
                        "@type": "BreadcrumbList",
                        "itemListElement": [{
                            "@type": "ListItem",
                            "position": 1,
                            "name": "97 Runners 홈",
                            "item": "%s/runners"
                        }]
                    }]
                    """.formatted(baseUrl, baseUrl))
                .build());

        return "runners/home";
    }

    @GetMapping("/runs")
    public String runList(@RequestParam(required = false) String from,
                          @RequestParam(required = false) String to,
                          Model model) {
        LocalDate fromDate = parseDateOrNull(from);
        LocalDate toDate = parseDateOrNull(to);
        List<Run> runs = runService.getAllRuns(fromDate, toDate);
        List<RunResponse> runResponses = runs.stream()
                .map(RunResponse::from)
                .collect(Collectors.toList());

        model.addAttribute("runs", runResponses);
        model.addAttribute("filterFrom", fromDate);
        model.addAttribute("filterTo", toDate);
        model.addAttribute("seo", SeoMetadata.builder()
                .title("런 목록 - 97 Runners")
                .description("97 Runners 러닝 크루의 정규런, 번개런 일정을 확인하고 출석 체크하세요.")
                .keywords(KEYWORDS)
                .robots("noindex, follow")
                .canonical(baseUrl + "/runners/runs")
                .hreflangEnabled(false)
                .ogImage(ogImage)
                .ogImageWidth(1280)
                .ogImageHeight(720)
                .build());
        return "runners/run-list";
    }

    @GetMapping("/runs/{id}")
    public String runDetail(@PathVariable Long id, Model model) {
        Run run = runService.getRunById(id);
        List<Attendance> attendances = attendanceService.getAttendancesByRunId(id);
        RunResponse runResponse = RunResponse.from(run);

        model.addAttribute("run", runResponse);
        model.addAttribute("attendances", attendances.stream()
                .map(AttendanceResponse::from)
                .collect(Collectors.toList()));
        model.addAttribute("seo", SeoMetadata.builder()
                .title(runResponse.formattedDate() + " " + runResponse.categoryDisplayName() + " - 97 Runners")
                .description("97 Runners " + runResponse.formattedDate() + " " + runResponse.categoryDisplayName() + " - " + runResponse.location() + "에서 함께 달려요!")
                .keywords(KEYWORDS)
                .robots("noindex, follow")
                .canonical(baseUrl + "/runners/runs/" + id)
                .hreflangEnabled(false)
                .ogImage(ogImage)
                .ogImageWidth(1280)
                .ogImageHeight(720)
                .build());

        return "runners/run-detail";
    }

    @GetMapping("/members")
    public String memberList(@RequestParam(required = false) String from,
                             @RequestParam(required = false) String to,
                             Model model) {
        LocalDate fromDate = parseDateOrNull(from);
        LocalDate toDate = parseDateOrNull(to);
        List<MemberAttendanceStatsDto> memberStats = attendanceService.getAllMemberStats(fromDate, toDate);
        List<MemberStatsResponse> memberResponses = memberStats.stream()
                .map(MemberStatsResponse::from)
                .collect(Collectors.toList());

        model.addAttribute("members", memberResponses);
        model.addAttribute("filterFrom", fromDate);
        model.addAttribute("filterTo", toDate);
        model.addAttribute("seo", SeoMetadata.builder()
                .title("출석 현황 - 97 Runners")
                .description("97 Runners 러닝 크루 멤버들의 출석 현황과 누적 거리를 확인하세요.")
                .keywords(KEYWORDS)
                .robots("noindex, follow")
                .canonical(baseUrl + "/runners/members")
                .hreflangEnabled(false)
                .ogImage(ogImage)
                .ogImageWidth(1280)
                .ogImageHeight(720)
                .build());
        return "runners/member-list";
    }

    @GetMapping("/members/{name}")
    public String memberDetail(@PathVariable String name, Model model) {
        List<Attendance> attendances = attendanceService.getAttendancesByParticipantName(name);

        List<AttendanceWithRunResponse> attendanceResponses = attendances.stream()
                .map(attendance -> {
                    Run run = runService.getRunById(attendance.getRunId());
                    return AttendanceWithRunResponse.from(attendance, run);
                })
                .collect(Collectors.toList());

        long regularCount = attendanceResponses.stream()
                .filter(a -> "REGULAR".equals(a.category()))
                .count();
        long lightningCount = attendanceResponses.stream()
                .filter(a -> "LIGHTNING".equals(a.category()))
                .count();

        model.addAttribute("memberName", name);
        model.addAttribute("attendances", attendanceResponses);
        model.addAttribute("regularCount", regularCount);
        model.addAttribute("lightningCount", lightningCount);
        model.addAttribute("totalCount", attendanceResponses.size());
        model.addAttribute("seo", SeoMetadata.builder()
                .title(name + " - 97 Runners")
                .description("97 Runners 멤버 " + name + "님의 출석 기록과 누적 거리를 확인하세요.")
                .keywords(KEYWORDS)
                .robots("noindex, follow")
                .canonical(baseUrl + "/runners/members/" + name)
                .hreflangEnabled(false)
                .ogImage(ogImage)
                .ogImageWidth(1280)
                .ogImageHeight(720)
                .build());

        return "runners/member-detail";
    }

    @GetMapping("/announce")
    public String announcePage(Model model) {
        model.addAttribute("seo", SeoMetadata.builder()
                .title("공지 이미지 생성기 - 97 Runners")
                .description("97 Runners 러닝 크루 공지 이미지를 쉽게 만들어보세요. 날짜, 시간, 장소를 입력하면 공유 가능한 이미지가 생성됩니다.")
                .keywords(KEYWORDS)
                .robots("noindex, follow")
                .canonical(baseUrl + "/runners/announce")
                .hreflangEnabled(false)
                .ogImage(ogImage)
                .ogImageWidth(1280)
                .ogImageHeight(720)
                .build());
        return "runners/announce";
    }

    @GetMapping("/runs/new")
    public String newRunForm(Model model) {
        model.addAttribute("categories", RunCategory.values());
        model.addAttribute("seo", SeoMetadata.builder()
                .title("새 런 만들기 - 97 Runners")
                .description("97 Runners 러닝 크루의 새로운 런을 등록하세요.")
                .keywords(KEYWORDS)
                .robots("noindex, nofollow")
                .canonical(baseUrl + "/runners/runs/new")
                .hreflangEnabled(false)
                .ogImage(ogImage)
                .ogImageWidth(1280)
                .ogImageHeight(720)
                .build());
        return "runners/run-form";
    }

    @PostMapping("/runs/create")
    public String createRun(@Valid @ModelAttribute RunCreateRequest request,
                            BindingResult bindingResult,
                            RedirectAttributes redirectAttributes,
                            Model model) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("categories", RunCategory.values());
            model.addAttribute("errors", bindingResult.getAllErrors());
            model.addAttribute("seo", SeoMetadata.builder()
                    .title("새 런 만들기 - 97 Runners")
                    .description("97 Runners 러닝 크루의 새로운 런을 등록하세요.")
                    .keywords(KEYWORDS)
                    .robots("noindex, nofollow")
                    .canonical(baseUrl + "/runners/runs/new")
                    .hreflangEnabled(false)
                    .ogImage(ogImage)
                    .ogImageWidth(1280)
                    .ogImageHeight(720)
                    .build());
            return "runners/run-form";
        }

        Run run = runService.createRun(
            request.date(),
            request.time(),
            request.location(),
            RunCategory.valueOf(request.category())
        );

        redirectAttributes.addFlashAttribute("message", "런이 생성되었습니다.");
        return localeLinks.redirect("/runners/runs/" + run.getId());
    }

    // 잘못된 값은 무시하고 무제한 취급 — 공개 페이지 봇 스캔이 500 을 유발하지 않도록
    // (WebConfig 의 ignoreInvalidLocale 과 같은 원칙)
    private static LocalDate parseDateOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
