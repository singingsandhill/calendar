package me.singingsandhill.calendar.common.presentation.controller;

import me.singingsandhill.calendar.common.application.service.SitemapService;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * SEO 정적 파일 제공 컨트롤러.
 * /{ownerId} 라우트보다 높은 우선순위로 SEO 관련 정적 파일을 제공합니다.
 */
@RestController
public class StaticResourceController {

    private static final MediaType TEXT_PLAIN_UTF8 = new MediaType("text", "plain", StandardCharsets.UTF_8);

    private final SitemapService sitemapService;
    private final MessageSource messageSource;

    public StaticResourceController(SitemapService sitemapService, MessageSource messageSource) {
        this.sitemapService = sitemapService;
        this.messageSource = messageSource;
    }

    @GetMapping(value = "/robots.txt")
    public ResponseEntity<Resource> robotsTxt() {
        Resource resource = new ClassPathResource("static/robots.txt");
        return ResponseEntity.ok()
                .contentType(TEXT_PLAIN_UTF8)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(24)))
                .body(resource);
    }

    @GetMapping(value = "/ads.txt")
    public ResponseEntity<Resource> adsTxt() {
        Resource resource = new ClassPathResource("static/ads.txt");
        return ResponseEntity.ok()
                .contentType(TEXT_PLAIN_UTF8)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(24)))
                .body(resource);
    }

    @GetMapping(value = "/1dfcb4404e1d4f6fae3423fd163f97b8.txt")
    public ResponseEntity<Resource> indexNowKey() {
        Resource resource = new ClassPathResource("static/1dfcb4404e1d4f6fae3423fd163f97b8.txt");
        return ResponseEntity.ok()
                .contentType(TEXT_PLAIN_UTF8)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)))
                .body(resource);
    }

    @GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> sitemapXml() {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_XML)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(24)))
                .body(sitemapService.generateSitemapXml());
    }

    @GetMapping(value = "/manifest.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> manifestJson(Locale locale) {
        String lang = "en".equals(locale.getLanguage()) ? "en-US" : "ko-KR";
        Map<String, Object> manifest = Map.ofEntries(
                Map.entry("name", messageSource.getMessage("seo.home.appName", null, locale)),
                Map.entry("short_name", messageSource.getMessage("seo.home.appName", null, locale)),
                Map.entry("description", messageSource.getMessage("seo.home.description", null, locale)),
                Map.entry("start_url", "/"),
                Map.entry("display", "standalone"),
                Map.entry("background_color", "#f5f5f5"),
                Map.entry("theme_color", "#3498db"),
                Map.entry("lang", lang),
                Map.entry("orientation", "portrait-primary"),
                Map.entry("categories", new String[]{"productivity", "utilities"}),
                Map.entry("icons", manifestIcons("/image/icons/icon"))
        );
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                .header("Vary", "Cookie")
                .body(manifest);
    }

    /** 러너 사이트(runners.datedate.site) 전용 — 97 Runners 이름·아이콘으로 설치된다. */
    @GetMapping(value = "/runners/manifest.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> runnersManifestJson() {
        Map<String, Object> manifest = Map.ofEntries(
                Map.entry("name", "97 Runners"),
                Map.entry("short_name", "97 Runners"),
                Map.entry("description", "97 Runners 러닝 크루 - 출석 체크, 거리 기록, 랭킹 확인"),
                Map.entry("start_url", "/runners"),
                Map.entry("scope", "/runners"),
                Map.entry("display", "standalone"),
                Map.entry("background_color", "#ffffff"),
                Map.entry("theme_color", "#0f0f1a"),
                Map.entry("lang", "ko-KR"),
                Map.entry("orientation", "portrait-primary"),
                Map.entry("categories", new String[]{"sports", "fitness"}),
                Map.entry("icons", manifestIcons("/image/icons/runners-icon"))
        );
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                .body(manifest);
    }

    private static List<Map<String, String>> manifestIcons(String pathPrefix) {
        return List.of(
                manifestIcon(pathPrefix + "-192.png", "192x192", "any"),
                manifestIcon(pathPrefix + "-512.png", "512x512", "any"),
                manifestIcon(pathPrefix + "-maskable-192.png", "192x192", "maskable"),
                manifestIcon(pathPrefix + "-maskable-512.png", "512x512", "maskable"));
    }

    private static Map<String, String> manifestIcon(String src, String sizes, String purpose) {
        return Map.of("src", src, "sizes", sizes, "type", MediaType.IMAGE_PNG_VALUE, "purpose", purpose);
    }

    @GetMapping(value = "/favicon.svg", produces = "image/svg+xml")
    public Resource faviconSvg() {
        return new ClassPathResource("static/favicon.svg");
    }

    @GetMapping(value = "/favicon.ico")
    public ResponseEntity<Resource> faviconIco() {
        Resource resource = new ClassPathResource("static/favicon.svg");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("image/svg+xml"))
                .body(resource);
    }

    @GetMapping(value = "/apple-touch-icon.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<Resource> appleTouchIcon() {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)))
                .body(new ClassPathResource("static/apple-touch-icon.png"));
    }
}
