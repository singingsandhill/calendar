package me.singingsandhill.calendar.datedate.presentation.controller;

import java.time.Clock;
import java.time.Year;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import me.singingsandhill.calendar.common.presentation.LocaleLinks;
import me.singingsandhill.calendar.datedate.application.dto.RecapDto;
import me.singingsandhill.calendar.datedate.application.service.RecapService;
import me.singingsandhill.calendar.datedate.application.service.RecapShareService;
import me.singingsandhill.calendar.datedate.application.service.SeoService;
import me.singingsandhill.calendar.datedate.domain.recap.RecapShare;
import me.singingsandhill.calendar.datedate.presentation.support.AuthenticatedUsers;

@Controller
public class RecapController {

    private final RecapService recapService;
    private final RecapShareService recapShareService;
    private final SeoService seoService;
    private final Clock clock;
    private final String baseUrl;
    private final LocaleLinks localeLinks;

    public RecapController(RecapService recapService,
                           RecapShareService recapShareService,
                           SeoService seoService,
                           Clock clock,
                           @Value("${app.base-url}") String baseUrl,
                           LocaleLinks localeLinks) {
        this.recapService = recapService;
        this.recapShareService = recapShareService;
        this.seoService = seoService;
        this.clock = clock;
        this.baseUrl = baseUrl;
        this.localeLinks = localeLinks;
    }

    @GetMapping("/recap")
    public String currentYearRecap() {
        return localeLinks.redirect("/recap/" + Year.now(clock).getValue());
    }

    @GetMapping("/recap/{year:\\d{4}}")
    public String recap(@PathVariable int year, Authentication authentication, Model model) {
        Long userId = AuthenticatedUsers.currentUserId(authentication).orElseThrow();
        RecapDto recap = recapService.buildRecap(userId, year);
        model.addAttribute("recap", recap);
        model.addAttribute("seo", seoService.getRecapSeo(year));
        return "recap/recap";
    }

    @PostMapping("/recap/{year:\\d{4}}/share")
    public String createShare(@PathVariable int year, Authentication authentication,
                              RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("shareUrl", createShareUrl(year, authentication));
        return localeLinks.redirect("/recap/" + year);
    }

    /** 화면을 새로 열지 않고 링크만 받는 경로(recap.html 스크립트). 스크립트가 실패하면 위 폼 제출이 그대로 동작한다. */
    @PostMapping(value = "/recap/{year:\\d{4}}/share", headers = "X-Requested-With=fetch")
    @ResponseBody
    public Map<String, String> createShareJson(@PathVariable int year, Authentication authentication) {
        return Map.of("shareUrl", createShareUrl(year, authentication));
    }

    private String createShareUrl(int year, Authentication authentication) {
        Long userId = AuthenticatedUsers.currentUserId(authentication).orElseThrow();
        return baseUrl + "/recap/share/" + recapShareService.getOrCreateShare(userId, year).getToken();
    }

    @GetMapping("/recap/share/{token}")
    public String sharedRecap(@PathVariable String token, Model model) {
        RecapShare share = recapShareService.getByToken(token);
        RecapDto recap = recapService.buildRecap(share.getUserId(), share.getYear());
        model.addAttribute("recap", recap);
        model.addAttribute("seo", seoService.getRecapShareSeo(recap.nickname(), recap.year(), token));
        return "recap/share";
    }
}
