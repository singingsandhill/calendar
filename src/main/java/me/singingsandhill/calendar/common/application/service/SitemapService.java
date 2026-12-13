package me.singingsandhill.calendar.common.application.service;

import me.singingsandhill.calendar.common.application.dto.SitemapEntry;
import me.singingsandhill.calendar.datedate.domain.guide.GuideSlug;
import me.singingsandhill.calendar.datedate.domain.guide.GuideSlugs;
import me.singingsandhill.calendar.datedate.domain.location.LocationRepository;
import me.singingsandhill.calendar.datedate.domain.menu.MenuRepository;
import me.singingsandhill.calendar.datedate.domain.usecase.UseCaseSlugs;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * sitemap.xml 동적 생성.
 *
 * <p>코어 6페이지({@code /, /guide, /about, /privacy, /terms, /faq})는 한/영 양방향 (bilingual=true) 으로
 * 기록되어 각 언어별로 별도 {@code <url>} 블록과 xhtml:link rel=alternate 엔트리를 포함한다.
 * 그 외 콘텐츠·도구 페이지({@code /guides*, /use-cases*, /tools/date-diff, /insights/trends})는 한국어 단독
 * 색인 정책(ADR common/seo/0016)에 따라 {@code bilingual=false} 로 한국어 URL 만 발행한다.
 * UGC/스케줄 페이지는 sitemap 에 포함하지 않고 컨트롤러 단위 noindex 메타로 색인을 차단한다.
 *
 * <p>{@code /runners/*} 는 AdSense 의 *사이트 테마와 무관한 페이지* (AS-Content) 신호 회피를 위해
 * sitemap 에서 완전히 제외한다 — 컨트롤러는 여전히 직접 URL 접근에 응답하지만 noindex 메타로 색인되지 않음.
 *
 * <p>lastmod 정책:
 * <ul>
 *   <li>정적 페이지: {@link BuildProperties#getTime()} (배포 시각). 빌드 시 {@code build-info.properties} 미생성이면 startup 시각 폴백.</li>
 *   <li>insights/trends: 인기 데이터(Location/Menu) 의 가장 최근 createdAt. 데이터가 아예 없으면
 *       엔트리 자체를 싣지 않는다 — 그 경우 페이지가 noindex 로 응답하므로 sitemap 에 광고하면 모순.</li>
 * </ul>
 */
@Service
public class SitemapService {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private final String baseUrl;
    private final OffsetDateTime buildTime;
    private final LocationRepository locationRepository;
    private final MenuRepository menuRepository;

    public SitemapService(
            @Value("${app.base-url:https://datedate.site}") String baseUrl,
            @Autowired(required = false) BuildProperties buildProperties,
            @Autowired(required = false) LocationRepository locationRepository,
            @Autowired(required = false) MenuRepository menuRepository
    ) {
        this.baseUrl = baseUrl;
        this.buildTime = resolveBuildTime(buildProperties);
        this.locationRepository = locationRepository;
        this.menuRepository = menuRepository;
    }

    private static OffsetDateTime resolveBuildTime(BuildProperties buildProperties) {
        Instant instant = buildProperties != null ? buildProperties.getTime() : Instant.now();
        return instant.atZone(KST).toOffsetDateTime();
    }

    public List<SitemapEntry> getSitemapEntries() {
        List<SitemapEntry> entries = new ArrayList<>(List.of(
                // 코어 7페이지: 한/영 양방향 색인 (ADR common/seo/0016, 0019)
                new SitemapEntry(baseUrl + "/",                            buildTime, "monthly", "1.0", true),
                new SitemapEntry(baseUrl + "/guide",                       buildTime, "monthly", "0.9", true),
                new SitemapEntry(baseUrl + "/about",                       buildTime, "monthly", "0.6", true),
                new SitemapEntry(baseUrl + "/contact",                     buildTime, "monthly", "0.6", true),
                new SitemapEntry(baseUrl + "/privacy",                     buildTime, "yearly",  "0.4", true),
                new SitemapEntry(baseUrl + "/terms",                       buildTime, "yearly",  "0.4", true),
                new SitemapEntry(baseUrl + "/faq",                         buildTime, "monthly", "0.8", true),
                // 콘텐츠·도구 허브 및 도구 4종: 한국어 단독 색인 (EN ?lang=en 은 noindex, follow, ADR common/seo/0020)
                new SitemapEntry(baseUrl + "/tools",                       buildTime, "monthly", "0.7", false),
                new SitemapEntry(baseUrl + "/tools/date-diff",             buildTime, "monthly", "0.8", false),
                new SitemapEntry(baseUrl + "/tools/korean-holidays",       buildTime, "monthly", "0.8", false),
                new SitemapEntry(baseUrl + "/tools/d-day",                 buildTime, "monthly", "0.8", false),
                new SitemapEntry(baseUrl + "/tools/split-bill",            buildTime, "monthly", "0.8", false),
                new SitemapEntry(baseUrl + "/use-cases",                   buildTime, "monthly", "0.6", false),
                new SitemapEntry(baseUrl + "/guides",                      buildTime, "monthly", "0.6", false)
        ));

        // /insights/trends 는 실제 인기 데이터가 있을 때만 한국어 단독으로 sitemap 에 포함.
        // 데이터가 없으면 SeoService 가 noindex 메타를 내보내므로, sitemap 에 광고하면 모순.
        computeInsightsLastmodIfPresent().ifPresent(lastmod ->
                entries.add(new SitemapEntry(baseUrl + "/insights/trends", lastmod, "weekly", "0.8", false))
        );

        for (String slug : UseCaseSlugs.ALL) {
            entries.add(new SitemapEntry(
                    baseUrl + "/use-cases/" + slug,
                    buildTime,
                    "monthly",
                    "0.7",
                    false
            ));
        }

        // guides 기사는 빌드 시각이 아니라 SSOT 의 수정일을 lastmod 로 쓴다 —
        // 기사 단위의 정직한 갱신 신호 (ADR common/seo/0003). 한국어 단독 색인 (ADR common/seo/0016).
        for (GuideSlug guide : GuideSlugs.ALL) {
            entries.add(new SitemapEntry(
                    baseUrl + "/guides/" + guide.slug(),
                    guide.modified().atStartOfDay(KST).toOffsetDateTime(),
                    "monthly",
                    "0.7",
                    false
            ));
        }

        return entries;
    }

    /**
     * 인기 콘텐츠가 마지막으로 추가된 시각. Location/Menu 둘 다 비어 있으면 {@link Optional#empty()} 반환
     * (= /insights/trends 페이지가 InsightsController 에서 noindex 로 응답하므로 sitemap 에서도 제외).
     */
    private Optional<OffsetDateTime> computeInsightsLastmodIfPresent() {
        Optional<LocalDateTime> latestLocation = locationRepository != null
                ? locationRepository.findLatestActivity()
                : Optional.empty();
        Optional<LocalDateTime> latestMenu = menuRepository != null
                ? menuRepository.findLatestActivity()
                : Optional.empty();

        return latestLocation
                .map(l -> latestMenu.map(m -> m.isAfter(l) ? m : l).orElse(l))
                .or(() -> latestMenu)
                .map(this::toOffsetDateTime);
    }

    private OffsetDateTime toOffsetDateTime(LocalDateTime ldt) {
        return ldt.atZone(KST).toOffsetDateTime();
    }

    public String generateSitemapXml() {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\"")
           .append(" xmlns:xhtml=\"http://www.w3.org/1999/xhtml\">\n");

        for (SitemapEntry entry : getSitemapEntries()) {
            if (entry.bilingual()) {
                String koUrl = entry.loc();
                String enUrl = appendLangEn(entry.loc());
                appendUrl(xml, koUrl, entry, koUrl, enUrl);
                appendUrl(xml, enUrl, entry, koUrl, enUrl);
            } else {
                appendUrl(xml, entry.loc(), entry, null, null);
            }
        }

        xml.append("</urlset>");
        return xml.toString();
    }

    /** 단일 {@code <url>} 블록을 추가한다. ko/en URL 이 제공되면 xhtml:link 대체 URL 도 기록. */
    private void appendUrl(StringBuilder xml, String loc, SitemapEntry entry,
                           String koUrl, String enUrl) {
        xml.append("  <url>\n");
        xml.append("    <loc>").append(escapeXml(loc)).append("</loc>\n");
        xml.append("    <lastmod>").append(ISO.format(entry.lastmod())).append("</lastmod>\n");
        xml.append("    <changefreq>").append(entry.changefreq()).append("</changefreq>\n");
        xml.append("    <priority>").append(entry.priority()).append("</priority>\n");
        if (koUrl != null && enUrl != null) {
            xml.append("    <xhtml:link rel=\"alternate\" hreflang=\"ko\" href=\"").append(escapeXml(koUrl)).append("\"/>\n");
            xml.append("    <xhtml:link rel=\"alternate\" hreflang=\"en\" href=\"").append(escapeXml(enUrl)).append("\"/>\n");
            xml.append("    <xhtml:link rel=\"alternate\" hreflang=\"x-default\" href=\"").append(escapeXml(koUrl)).append("\"/>\n");
        }
        xml.append("  </url>\n");
    }

    private static String appendLangEn(String url) {
        return url + (url.contains("?") ? "&" : "?") + "lang=en";
    }

    /** XML attribute/content 에 들어가는 5개 미리 정의된 엔티티만 escape 한다. */
    static String escapeXml(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&'  -> sb.append("&amp;");
                case '<'  -> sb.append("&lt;");
                case '>'  -> sb.append("&gt;");
                case '"'  -> sb.append("&quot;");
                case '\'' -> sb.append("&apos;");
                default   -> sb.append(c);
            }
        }
        return sb.toString();
    }
}
