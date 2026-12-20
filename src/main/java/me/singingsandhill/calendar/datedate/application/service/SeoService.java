package me.singingsandhill.calendar.datedate.application.service;

import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;

import me.singingsandhill.calendar.common.presentation.dto.SeoMetadata;
import me.singingsandhill.calendar.datedate.application.exception.GuideNotFoundException;
import me.singingsandhill.calendar.datedate.domain.guide.GuideSlug;
import me.singingsandhill.calendar.datedate.domain.guide.GuideSlugs;
import me.singingsandhill.calendar.datedate.domain.release.ReleaseNotes;
import me.singingsandhill.calendar.datedate.domain.usecase.UseCaseSlugs;

/**
 * 페이지별 SEO 메타데이터를 로케일에 맞춰 빌드한다.
 *
 * 모든 문자열은 {@code messages[_en].properties} 에서 읽어오며, 한국어 canonical URL 은
 * {@code baseUrl + path}, 영어 canonical URL 은 {@code baseUrl + path + "?lang=en"} 형태로
 * 구성되어 hreflang 이 중복 인덱싱 없이 언어별로 나뉘도록 한다.
 */
@Service
public class SeoService {

    @Value("${app.base-url:https://datedate.site}")
    private String baseUrl;

    private static final String DEFAULT_OG_IMAGE = "/og-image.jpg";
    /** 가이드 템플릿의 FAQ 반복 수(#numbers.sequence(1, 3))와 같아야 한다. */
    private static final int GUIDE_FAQ_COUNT = 3;
    /** 도구 화면 FAQ 문항 수 = 템플릿 #numbers.sequence 상한 (ADR common/seo/0023, ToolFaqStructuredDataTest 가 대조). */
    static final int DATE_DIFF_FAQ_COUNT = 5;
    static final int D_DAY_FAQ_COUNT = 6;
    static final int SPLIT_BILL_FAQ_COUNT = 6;
    /** 일정 미리보기(og:description) 최대 글자 수 — 카톡 미리보기 설명은 2줄 안팎에서 잘린다. */
    private static final int SCHEDULE_PREVIEW_MAX = 80;
    /** Organization·publisher 로고. Google 로고 가이드(정사각형, 112px 이상)에 맞춘 512×512 — 가로형 OG 이미지를 로고로 쓰지 않는다. */
    private static final String LOGO_IMAGE = "/logo.png";
    private static final String BRAND_NAME = "DateDate";
    private static final String CONTACT_EMAIL = "contact@datedate.site";
    private static final String OPERATOR_GITHUB = "https://github.com/singingsandhill";

    private final MessageSource messageSource;

    public SeoService(MessageSource messageSource) {
        this.messageSource = messageSource;
    }

    // ===== 로케일/메시지/URL 헬퍼 =====

    private Locale currentLocale() {
        return LocaleContextHolder.getLocale();
    }

    private boolean isEnglish() {
        return "en".equalsIgnoreCase(currentLocale().getLanguage());
    }

    private String m(String key) {
        return messageSource.getMessage(key, null, currentLocale());
    }

    private String m(String key, Object... args) {
        return messageSource.getMessage(key, args, currentLocale());
    }

    /** 키가 없거나 값이 빈 문자열이면 빈 문자열을 반환한다. JSON-LD 등 선택적 블록 빌드에 사용. */
    private String mOrEmpty(String key) {
        return messageSource.getMessage(key, null, "", currentLocale());
    }

    /** {@link #m(String, Object...)} 결과를 JSON 문자열에 안전하게 끼워넣을 수 있도록 이스케이프. */
    private String mJson(String key) {
        return jsonEscape(m(key));
    }

    private String mJson(String key, Object... args) {
        return jsonEscape(m(key, args));
    }

    /** JSON 문자열 값에 허용되지 않는 문자를 이스케이프한다 (RFC 8259 기준). */
    private static String jsonEscape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.toString();
    }

    private String canonicalKo(String path) {
        return baseUrl + path;
    }

    private String canonicalEn(String path) {
        String url = baseUrl + path;
        return url + (url.contains("?") ? "&" : "?") + "lang=en";
    }

    private String currentCanonical(String path) {
        return isEnglish() ? canonicalEn(path) : canonicalKo(path);
    }

    /** 한국어 단독 색인 페이지용 robots — 영문(?lang=en)은 UI 토글은 유지하되 색인 제외 (ADR common/seo/0016). */
    private String koOnlyRobots() {
        return isEnglish() ? "noindex, follow" : "index, follow";
    }

    private String ogLocale() {
        return isEnglish() ? "en_US" : "ko_KR";
    }

    private String inLanguage() {
        return m("seo.common.inLanguage");
    }

    private String priceCurrency() {
        return m("seo.common.priceCurrency");
    }

    /** 홈 → 현재 페이지 2단계 BreadcrumbList. 허브가 없는 페이지용 — {@link #breadcrumbJsonLd(String[]...)} 참고. */
    private String breadcrumbJsonLd(String leafName, String leafPath) {
        return breadcrumbJsonLd(new String[] {leafName, leafPath});
    }

    /** 홈 → 허브 → 현재 페이지 3단계 BreadcrumbList. 허브가 있는 활용 사례·모임 노하우 상세용 (ADR common/seo/0012). */
    private String breadcrumbJsonLd(String hubName, String hubPath, String leafName, String leafPath) {
        return breadcrumbJsonLd(new String[] {hubName, hubPath}, new String[] {leafName, leafPath});
    }

    /**
     * 홈을 첫 항목으로 두고 {@code {name, path}} 크럼을 순서대로 이은 BreadcrumbList 객체를 만든다.
     *
     * <p>Google 은 <em>마지막을 제외한</em> 모든 {@code ListItem} 에 {@code item} 을 요구한다. 여기서는
     * 마지막 항목까지 전부 채워 계층이 늘어나도 규칙이 깨지지 않게 한다 — 중간 항목에 {@code item} 이 없어
     * use-case 5개와 date-diff 가 리치 결과에서 제외된 전례가 있다 (ADR common/seo/0008).
     *
     * <p>URL 은 같은 JSON-LD 안의 {@code "url"} 필드와 동일하게 {@code baseUrl + path} (ko 정규 URL) 을 쓴다.
     *
     * @param crumbs {@code {이스케이프 전 이름, "/" 로 시작하는 경로}} — 이름은 내부에서 {@link #jsonEscape} 처리한다
     */
    private String breadcrumbJsonLd(String[]... crumbs) {
        StringBuilder items = new StringBuilder("""
                    {
                        "@type": "ListItem",
                        "position": 1,
                        "name": "%s",
                        "item": "%s/"
                    }""".formatted(mJson("seo.breadcrumb.home"), baseUrl));
        for (int i = 0; i < crumbs.length; i++) {
            items.append(",\n").append("""
                    {
                        "@type": "ListItem",
                        "position": %d,
                        "name": "%s",
                        "item": "%s%s"
                    }""".formatted(i + 2, jsonEscape(crumbs[i][0]), baseUrl, crumbs[i][1]));
        }
        return """
            {
                "@context": "https://schema.org",
                "@type": "BreadcrumbList",
                "itemListElement": [
            %s
                ]
            }""".formatted(items);
    }

    // ===== 페이지별 SEO =====

    /** 홈페이지 (랜딩). */
    public SeoMetadata getHomeSeo() {
        String path = "/";
        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "WebApplication",
                "name": "%s",
                "alternateName": ["약속 잡기", "Group Scheduling"],
                "description": "%s",
                "url": "%s",
                "applicationCategory": "UtilitiesApplication",
                "operatingSystem": "All",
                "offers": {
                    "@type": "Offer",
                    "price": "0",
                    "priceCurrency": "%s"
                },
                "inLanguage": ["ko-KR", "en-US"],
                "publisher": {
                    "@type": "Organization",
                    "name": "%s",
                    "url": "%s"
                }
            },
            {
                "@context": "https://schema.org",
                "@type": "WebSite",
                "name": "%s",
                "alternateName": ["약속 잡기", "Group Scheduling"],
                "url": "%s",
                "inLanguage": ["ko-KR", "en-US"],
                "publisher": {
                    "@type": "Organization",
                    "name": "%s",
                    "url": "%s"
                }
            },
            {
                "@context": "https://schema.org",
                "@type": "Organization",
                "name": "%s",
                "url": "%s",
                "logo": "%s/logo.png",
                "description": "%s",
                "email": "%s",
                "sameAs": [
                    "%s"
                ]
            },
            {
                "@context": "https://schema.org",
                "@type": "BreadcrumbList",
                "itemListElement": [
                    {
                        "@type": "ListItem",
                        "position": 1,
                        "name": "%s",
                        "item": "%s/"
                    }
                ]
            }]
            """.formatted(
                mJson("seo.home.appName"),
                mJson("seo.home.appDescription"),
                baseUrl,
                priceCurrency(),
                mJson("seo.home.appName"),
                baseUrl,
                mJson("seo.home.appName"),
                baseUrl,
                mJson("seo.home.appName"),
                baseUrl,
                mJson("seo.home.appName"),
                baseUrl,
                baseUrl,
                mJson("seo.home.orgDescription"),
                CONTACT_EMAIL,
                OPERATOR_GITHUB,
                mJson("seo.breadcrumb.home"),
                baseUrl
            );

        return SeoMetadata.builder()
            .title(m("seo.home.title"))
            .description(m("seo.home.description"))
            .keywords(m("seo.home.keywords"))
            .robots("index, follow")
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogTitle(m("seo.home.ogTitle"))
            .ogDescription(m("seo.home.ogDescription"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            // 홈은 광고 슬롯 0개 — 스크립트 로드도 차단해 자동광고 CLS 재발 경로 제거 (ADR common/seo/0010)
            .adsEnabled(false)
            .hreflangEnabled(true)
            .build();
    }

    /** 대시보드 (UGC, noindex). */
    public SeoMetadata getDashboardSeo(String ownerId) {
        String path = "/" + ownerId;
        return SeoMetadata.builder()
            .title(m("seo.dashboard.title", ownerId))
            .description(m("seo.dashboard.description", ownerId))
            .robots("noindex, nofollow")
            .canonical(canonicalKo(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .hreflangEnabled(false)
            .build();
    }

    /** 카카오 로그인 페이지 (noindex). */
    public SeoMetadata getLoginSeo() {
        String path = "/login";
        return SeoMetadata.builder()
            .title(m("seo.login.title"))
            .description(m("seo.login.description"))
            .robots("noindex, nofollow")
            .canonical(canonicalKo(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .hreflangEnabled(false)
            .build();
    }

    /** 마이페이지 (noindex). */
    public SeoMetadata getMyPageSeo() {
        String path = "/me";
        return SeoMetadata.builder()
            .title(m("seo.mypage.title"))
            .description(m("seo.mypage.description"))
            .robots("noindex, nofollow")
            .canonical(canonicalKo(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .hreflangEnabled(false)
            .build();
    }

    /** 연간 recap 본인 페이지 (noindex). */
    public SeoMetadata getRecapSeo(int year) {
        String path = "/recap/" + year;
        return SeoMetadata.builder()
            .title(m("seo.recap.title", year))
            .description(m("seo.recap.description", year))
            .robots("noindex, nofollow")
            .canonical(canonicalKo(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .hreflangEnabled(false)
            .build();
    }

    /** recap 공유 페이지 (공개 URL 이지만 개인 데이터 — noindex, OG 는 카카오톡 미리보기용). */
    public SeoMetadata getRecapShareSeo(String nickname, int year, String token) {
        String path = "/recap/share/" + token;
        return SeoMetadata.builder()
            .title(m("seo.recapShare.title", nickname, year))
            .description(m("seo.recapShare.description", nickname, year))
            .robots("noindex, nofollow")
            .canonical(canonicalKo(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("article")
            .ogTitle(m("seo.recapShare.title", nickname, year))
            .ogDescription(m("seo.recapShare.description", nickname, year))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .hreflangEnabled(false)
            .build();
    }

    /** 일정 뷰 (UGC, noindex). */
    public SeoMetadata getScheduleSeo(String ownerId, int year, int month) {
        return getScheduleSeo(ownerId, year, month, null);
    }

    /**
     * 일정 화면. 색인하지 않지만 카톡·메신저 미리보기(OG)가 공유의 첫인상이라 og:title 에 브랜드를 넣고,
     * 일정 설명이 있으면 og:description 으로 쓴다. 카카오가 미리보기를 캐시하므로 참여 인원처럼 바뀌는 값은 넣지 않는다.
     */
    public SeoMetadata getScheduleSeo(String ownerId, int year, int month, String scheduleDescription) {
        String path = "/" + ownerId + "/" + year + "/" + month;
        String ogDescription = previewText(scheduleDescription);
        if (ogDescription.isEmpty()) {
            ogDescription = m("seo.schedule.ogDescription", ownerId, year, month);
        }
        return SeoMetadata.builder()
            .title(m("seo.schedule.title", ownerId, year, month))
            .description(m("seo.schedule.description", ownerId, year, month))
            .robots("noindex, nofollow")
            .canonical(canonicalKo(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("article")
            .ogTitle(m("seo.schedule.ogTitle", ownerId, year, month))
            .ogDescription(ogDescription)
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .hreflangEnabled(false)
            .build();
    }

    /** 사용 가이드 (HowTo). */
    public SeoMetadata getGuideSeo() {
        String path = "/guide";
        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "HowTo",
                "name": "%s",
                "description": "%s",
                "totalTime": "PT2M",
                "tool": {
                    "@type": "HowToTool",
                    "name": "%s"
                },
                "step": [
                    {
                        "@type": "HowToStep",
                        "position": 1,
                        "name": "%s",
                        "text": "%s",
                        "url": "%s/guide#step-1"
                    },
                    {
                        "@type": "HowToStep",
                        "position": 2,
                        "name": "%s",
                        "text": "%s",
                        "url": "%s/guide#step-2"
                    },
                    {
                        "@type": "HowToStep",
                        "position": 3,
                        "name": "%s",
                        "text": "%s",
                        "url": "%s/guide#step-3"
                    },
                    {
                        "@type": "HowToStep",
                        "position": 4,
                        "name": "%s",
                        "text": "%s",
                        "url": "%s/guide#step-4"
                    },
                    {
                        "@type": "HowToStep",
                        "position": 5,
                        "name": "%s",
                        "text": "%s",
                        "url": "%s/guide#step-5"
                    },
                    {
                        "@type": "HowToStep",
                        "position": 6,
                        "name": "%s",
                        "text": "%s",
                        "url": "%s/guide#step-6"
                    }
                ]
            },
            %s]
            """.formatted(
                mJson("seo.guide.howTo.name"),
                mJson("seo.guide.howTo.description"),
                mJson("seo.guide.howTo.tool"),
                mJson("seo.guide.step1.name"), mJson("seo.guide.step1.text"), baseUrl,
                mJson("seo.guide.step2.name"), mJson("seo.guide.step2.text"), baseUrl,
                mJson("seo.guide.step3.name"), mJson("seo.guide.step3.text"), baseUrl,
                mJson("seo.guide.step4.name"), mJson("seo.guide.step4.text"), baseUrl,
                mJson("seo.guide.step5.name"), mJson("seo.guide.step5.text"), baseUrl,
                mJson("seo.guide.step6.name"), mJson("seo.guide.step6.text"), baseUrl,
                breadcrumbJsonLd(m("seo.breadcrumb.guide"), path)
            );

        return SeoMetadata.builder()
            .title(m("seo.guide.title"))
            .description(m("seo.guide.description"))
            .keywords(m("seo.guide.keywords"))
            .robots("index, follow")
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("article")
            .ogTitle(m("seo.guide.ogTitle"))
            .ogDescription(m("seo.guide.ogDescription"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(true)
            .hreflangEnabled(true)
            .build();
    }

    /** 활용 사례 허브 (/use-cases) — 슬러그 상세로 안내하는 CollectionPage. 내비게이션 페이지라 광고 없음. */
    public SeoMetadata getUseCasesIndexSeo() {
        String path = "/use-cases";

        StringBuilder itemsJson = new StringBuilder();
        List<String> slugs = UseCaseSlugs.ALL;
        for (int i = 0; i < slugs.size(); i++) {
            String slug = slugs.get(i);
            itemsJson.append("""
                {
                    "@type": "ListItem",
                    "position": %d,
                    "name": "%s",
                    "item": "%s/use-cases/%s"
                }""".formatted(i + 1, mJson("seo.useCase." + slug + ".title"), baseUrl, slug));
            if (i < slugs.size() - 1) itemsJson.append(",\n            ");
        }

        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "CollectionPage",
                "name": "%s",
                "description": "%s",
                "url": "%s/use-cases",
                "mainEntity": {
                    "@type": "ItemList",
                    "itemListElement": [
                        %s
                    ]
                }
            },
            %s]
            """.formatted(
                mJson("seo.breadcrumb.useCases"),
                mJson("seo.useCases.description"),
                baseUrl,
                itemsJson,
                breadcrumbJsonLd(m("seo.breadcrumb.useCases"), path)
            );

        return SeoMetadata.builder()
            .title(m("seo.useCases.title"))
            .description(m("seo.useCases.description"))
            .keywords(m("seo.useCases.keywords"))
            .robots(koOnlyRobots())
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogTitle(m("seo.useCases.title"))
            .ogDescription(m("seo.useCases.description"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(false)
            .hreflangEnabled(false)
            .build();
    }

    /** 모임 노하우 허브 (/guides) — 기사 목록 CollectionPage. 내비게이션 페이지라 광고 없음. */
    public SeoMetadata getGuidesIndexSeo() {
        String path = "/guides";

        StringBuilder itemsJson = new StringBuilder();
        List<GuideSlug> articles = GuideSlugs.ALL;
        for (int i = 0; i < articles.size(); i++) {
            String slug = articles.get(i).slug();
            itemsJson.append("""
                {
                    "@type": "ListItem",
                    "position": %d,
                    "name": "%s",
                    "item": "%s/guides/%s"
                }""".formatted(i + 1, mJson("guides.article." + slug + ".title"), baseUrl, slug));
            if (i < articles.size() - 1) itemsJson.append(",\n            ");
        }

        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "CollectionPage",
                "name": "%s",
                "description": "%s",
                "url": "%s/guides",
                "mainEntity": {
                    "@type": "ItemList",
                    "itemListElement": [
                        %s
                    ]
                }
            },
            %s]
            """.formatted(
                mJson("seo.breadcrumb.guides"),
                mJson("seo.guides.description"),
                baseUrl,
                itemsJson,
                breadcrumbJsonLd(m("seo.breadcrumb.guides"), path)
            );

        return SeoMetadata.builder()
            .title(m("seo.guides.title"))
            .description(m("seo.guides.description"))
            .keywords(m("seo.guides.keywords"))
            .robots(koOnlyRobots())
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogTitle(m("seo.guides.title"))
            .ogDescription(m("seo.guides.description"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(false)
            .hreflangEnabled(false)
            .build();
    }

    /**
     * 모임 노하우 기사 (슬러그별) — Article JSON-LD.
     *
     * <p>datePublished/dateModified 는 {@link GuideSlugs} SSOT 에서 온다 — 사이트맵
     * lastmod·화면 바이라인과 같은 원천 (ADR common/seo/0003). 저자는 실존 개인 프로필
     * 없이 Organization(DateDate)으로만 표기한다 — 허위 신원은 그 자체가 정책 위반.
     */
    public SeoMetadata getGuideArticleSeo(String slug) {
        GuideSlug article = GuideSlugs.find(slug)
                .orElseThrow(() -> new GuideNotFoundException(slug));
        String path = "/guides/" + slug;
        String title = m("guides.article." + slug + ".title");
        String summary = m("guides.article." + slug + ".summary");
        // h1·headline 은 긴 제목을 유지하고, <title>·og:title 만 SERP 예산 안의 metaTitle 로 (ADR common/seo/0014)
        String metaTitle = mOrEmpty("guides.article." + slug + ".metaTitle");
        String serpTitle = (metaTitle.isEmpty() ? title : metaTitle) + " | " + BRAND_NAME;

        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "Article",
                "headline": "%s",
                "description": "%s",
                "datePublished": "%s",
                "dateModified": "%s",
                "author": {
                    "@type": "Organization",
                    "name": "%s",
                    "url": "%s"
                },
                "publisher": {
                    "@type": "Organization",
                    "name": "%s",
                    "logo": {
                        "@type": "ImageObject",
                        "url": "%s/logo.png"
                    }
                },
                "mainEntityOfPage": {
                    "@type": "WebPage",
                    "@id": "%s/guides/%s"
                },
                "image": "%s/image/guide/%s/%s",
                "inLanguage": "%s"
            },
            %s%s]
            """.formatted(
                jsonEscape(title),
                jsonEscape(summary),
                article.published().toString(),
                article.modified().toString(),
                BRAND_NAME, baseUrl + "/about",
                BRAND_NAME, baseUrl,
                baseUrl, slug,
                baseUrl, isEnglish() ? "en" : "ko", article.imageFile(),
                ogLocale().replace('_', '-'),
                breadcrumbJsonLd(m("seo.breadcrumb.guides"), "/guides", title, path),
                buildGuideFaqJsonLd(slug)
            );

        return SeoMetadata.builder()
            .title(serpTitle)
            .description(summary)
            .keywords(m("guides.article." + slug + ".keywords"))
            .robots(koOnlyRobots())
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("article")
            .ogTitle(serpTitle)
            .ogDescription(summary)
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(!isEnglish())
            .hreflangEnabled(false)
            .build();
    }

    /**
     * 가이드 본문 하단 FAQ(q1~q3)와 같은 내용의 FAQPage 객체를 앞에 쉼표를 붙여 반환, FAQ 가 없으면 빈 문자열.
     * 화면에 보이는 Q&A 와 구조화 데이터가 같은 메시지 키를 쓰므로 둘이 어긋나지 않는다 (ADR common/seo/0022).
     */
    private String buildGuideFaqJsonLd(String slug) {
        String prefix = "guides.article." + slug + ".faq";
        if (mOrEmpty(prefix + ".q1").isEmpty()) {
            return "";
        }
        return """
            ,
            {
                "@context": "https://schema.org",
                "@type": "FAQPage",
                "mainEntity": [
                    %s
                ]
            }""".formatted(buildFaqMainEntity(GUIDE_FAQ_COUNT, prefix));
    }

    /** 미리보기용 한 줄 — 공백·줄바꿈을 하나로 접고 80자에서 자른다. */
    private static String previewText(String text) {
        if (text == null) return "";
        String oneLine = text.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= SCHEDULE_PREVIEW_MAX ? oneLine : oneLine.substring(0, SCHEDULE_PREVIEW_MAX - 1) + "…";
    }

    /** 활용 사례 (슬러그별). */
    public SeoMetadata getUseCaseSeo(String slug) {
        String path = "/use-cases/" + slug;
        String title = m("seo.useCase." + slug + ".title");
        String description = m("seo.useCase." + slug + ".description");
        String howToJsonLd = buildUseCaseHowToJsonLd(slug, title, description);

        // FAQPage 블록은 슬러그가 FAQ 콘텐츠를 갖고 있을 때만 추가. q1 이 비어 있으면 슬러그가 아직
        // 5섹션 톤 전환을 거치지 않은 상태로 보고 FAQPage 를 emit 하지 않는다 — 빈 Q&A 의 SEO 손상 방지.
        String faqJsonLd = buildUseCaseFaqJsonLd(slug);
        String trailingObjects = faqJsonLd.isEmpty()
                ? howToJsonLd
                : howToJsonLd + ",\n            " + faqJsonLd;

        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "WebPage",
                "name": "%s | %s",
                "description": "%s",
                "url": "%s/use-cases/%s"
            },
            %s,
            %s]
            """.formatted(
                jsonEscape(title), BRAND_NAME,
                jsonEscape(description),
                baseUrl, slug,
                breadcrumbJsonLd(m("seo.breadcrumb.useCases"), "/use-cases", title, path),
                trailingObjects
            );

        return SeoMetadata.builder()
            .title(title + " | " + BRAND_NAME)
            .description(description)
            .keywords(title + ", " + m("seo.home.keywords"))
            .robots(koOnlyRobots())
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("article")
            .ogTitle(title + " | " + BRAND_NAME)
            .ogDescription(description)
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(!isEnglish())
            .hreflangEnabled(false)
            .build();
    }

    /**
     * 슬러그의 FAQ 콘텐츠가 있으면 FAQPage JSON-LD 객체를 반환, 없으면 빈 문자열.
     *
     * <p>q1 ~ q5 까지 5개 Q&A 의 첫 번째 (q1) 만 확인 — 콘텐츠 작성 시 q1~q5 / a1~a5 가 함께 채워지는 것을
     * 전제로 한다. 부분 채움은 콘텐츠 검수 단계에서 잡힌다.
     */
    private String buildUseCaseFaqJsonLd(String slug) {
        String prefix = "seo.useCase." + slug + ".section.faq";
        if (mOrEmpty(prefix + ".q1").isEmpty()) {
            return "";
        }
        return """
            {
                "@context": "https://schema.org",
                "@type": "FAQPage",
                "mainEntity": [
                    %s
                ]
            }""".formatted(buildFaqMainEntity(5, prefix));
    }

    private String buildUseCaseHowToJsonLd(String slug, String title, String description) {
        StringBuilder stepsJson = new StringBuilder();
        List<Integer> positions = List.of(1, 2, 3);
        for (int i = 0; i < positions.size(); i++) {
            int pos = positions.get(i);
            stepsJson.append("""
                {
                    "@type": "HowToStep",
                    "position": %d,
                    "name": "%s",
                    "text": "%s"
                }""".formatted(
                    pos,
                    mJson("seo.useCase." + slug + ".step" + pos + ".name"),
                    mJson("seo.useCase." + slug + ".step" + pos + ".text")
                ));
            if (i < positions.size() - 1) stepsJson.append(",\n            ");
        }

        return """
            {
                "@context": "https://schema.org",
                "@type": "HowTo",
                "name": "%s",
                "description": "%s",
                "step": [
                    %s
                ]
            }""".formatted(
                mJson("seo.useCase.howTo.nameFormat", title),
                jsonEscape(description),
                stepsJson
            );
    }

    /**
     * 모임 데이터 & 인기 트렌드.
     *
     * <p>{@code hasData=false} (인기 데이터·통계 모두 0) 인 경우 PP-Full 의 *콘텐츠가 거의 없는 화면*
     * 신호를 회피하기 위해 robots 를 {@code noindex, follow} 로, 광고를 OFF 로, hreflang 도 비활성으로
     * 강등한다. 데이터가 충분히 쌓인 다음 자연 색인을 유도.
     */
    public SeoMetadata getInsightsTrendsSeo(boolean hasData) {
        String path = "/insights/trends";
        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "WebPage",
                "name": "%s",
                "description": "%s",
                "url": "%s/insights/trends"
            },
            %s]
            """.formatted(
                mJson("seo.insights.webPageName"),
                mJson("seo.insights.webPageDescription"),
                baseUrl,
                breadcrumbJsonLd(m("seo.breadcrumb.insights"), path)
            );

        boolean indexable = hasData && !isEnglish();
        return SeoMetadata.builder()
            .title(m("seo.insights.title"))
            .description(m("seo.insights.description"))
            .keywords(m("seo.insights.keywords"))
            .robots(indexable ? "index, follow" : "noindex, follow")
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogTitle(m("seo.insights.ogTitle"))
            .ogDescription(m("seo.insights.ogDescription"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(indexable)
            .hreflangEnabled(false)
            .build();
    }

    /**
     * 서비스 소개 페이지 (/about).
     *
     * <p>JSON-LD 는 {@code AboutPage} + {@code Organization} (운영자/연락처/언어) +
     * {@code BreadcrumbList} 3개 객체를 emit. AdSense 의 *게시자 신원 명확성* 신호.
     * 광고는 OFF — 행동/안내 페이지.
     */
    public SeoMetadata getAboutSeo() {
        String path = "/about";
        String contactUrl = baseUrl + "/contact";
        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "AboutPage",
                "name": "%s",
                "description": "%s",
                "url": "%s%s",
                "inLanguage": "%s",
                "mainEntity": {
                    "@type": "Organization",
                    "name": "%s",
                    "url": "%s",
                    "logo": "%s%s",
                    "description": "%s",
                    "email": "%s",
                    "sameAs": [
                        "%s"
                    ],
                    "contactPoint": {
                        "@type": "ContactPoint",
                        "url": "%s",
                        "email": "%s",
                        "contactType": "customer support",
                        "availableLanguage": ["Korean", "English"]
                    }
                }
            },
            %s]
            """.formatted(
                mJson("seo.about.webPageName"),
                mJson("seo.about.webPageDescription"),
                baseUrl, path,
                inLanguage(),
                BRAND_NAME,
                baseUrl,
                baseUrl, LOGO_IMAGE,
                mJson("seo.about.description"),
                CONTACT_EMAIL,
                OPERATOR_GITHUB,
                contactUrl,
                CONTACT_EMAIL,
                breadcrumbJsonLd(m("seo.breadcrumb.about"), path)
            );

        return SeoMetadata.builder()
            .title(m("seo.about.title"))
            .description(m("seo.about.description"))
            .keywords(m("seo.about.keywords"))
            .robots("index, follow")
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogTitle(m("seo.about.ogTitle"))
            .ogDescription(m("seo.about.ogDescription"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(false)
            .hreflangEnabled(true)
            .build();
    }

    /**
     * 문의하기 페이지 (/contact) — ContactPage + Organization + BreadcrumbList (ADR common/seo/0019).
     * 광고는 OFF (행동/신뢰 안내 페이지), 한/영 양방향 색인.
     */
    public SeoMetadata getContactSeo() {
        String path = "/contact";
        String contactUrl = baseUrl + path;
        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "ContactPage",
                "name": "%s",
                "description": "%s",
                "url": "%s",
                "inLanguage": "%s",
                "mainEntity": {
                    "@type": "Organization",
                    "name": "%s",
                    "url": "%s",
                    "logo": "%s%s",
                    "email": "%s",
                    "sameAs": [
                        "%s"
                    ],
                    "contactPoint": {
                        "@type": "ContactPoint",
                        "url": "%s",
                        "email": "%s",
                        "contactType": "customer support",
                        "availableLanguage": ["Korean", "English"]
                    }
                }
            },
            %s]
            """.formatted(
                mJson("seo.contact.webPageName"),
                mJson("seo.contact.webPageDescription"),
                contactUrl,
                inLanguage(),
                BRAND_NAME,
                baseUrl,
                baseUrl, LOGO_IMAGE,
                CONTACT_EMAIL,
                OPERATOR_GITHUB,
                contactUrl,
                CONTACT_EMAIL,
                breadcrumbJsonLd(m("seo.breadcrumb.contact"), path)
            );

        return SeoMetadata.builder()
            .title(m("seo.contact.title"))
            .description(m("seo.contact.description"))
            .keywords(m("seo.contact.keywords"))
            .robots("index, follow")
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogTitle(m("seo.contact.ogTitle"))
            .ogDescription(m("seo.contact.ogDescription"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(false)
            .hreflangEnabled(true)
            .build();
    }

    /**
     * 업데이트 소식 (/updates) — 사용자에게 보이는 기능 변경 이력. WebPage(dateModified = 최신 소식 날짜) + BreadcrumbList.
     * 콘텐츠 페이지라 KO 단독 색인(ADR common/seo/0016), 행동 목적 화면이 아니어도 본문이 짧아 광고 OFF (ADR common/seo/0022).
     */
    public SeoMetadata getUpdatesSeo() {
        String path = "/updates";
        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "WebPage",
                "name": "%s",
                "description": "%s",
                "url": "%s%s",
                "dateModified": "%s",
                "inLanguage": "%s"
            },
            %s]
            """.formatted(
                mJson("seo.updates.webPageName"),
                mJson("seo.updates.webPageDescription"),
                baseUrl, path,
                ReleaseNotes.latestDate().toString(),
                inLanguage(),
                breadcrumbJsonLd(m("seo.breadcrumb.updates"), path)
            );

        return SeoMetadata.builder()
            .title(m("seo.updates.title"))
            .description(m("seo.updates.description"))
            .keywords(m("seo.updates.keywords"))
            .robots(koOnlyRobots())
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogTitle(m("seo.updates.ogTitle"))
            .ogDescription(m("seo.updates.ogDescription"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(false)
            .hreflangEnabled(false)
            .build();
    }

    /** 개인정보처리방침. */
    public SeoMetadata getPrivacySeo() {
        return buildSimpleWebPageSeo(
            "/privacy",
            "seo.privacy",
            "seo.breadcrumb.privacy"
        );
    }

    /** 이용약관. */
    public SeoMetadata getTermsSeo() {
        return buildSimpleWebPageSeo(
            "/terms",
            "seo.terms",
            "seo.breadcrumb.terms"
        );
    }

    /** WebPage + BreadcrumbList 만 들어가는 간단 페이지 공통 빌더. */
    private SeoMetadata buildSimpleWebPageSeo(String path, String prefix, String breadcrumbKey) {
        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "WebPage",
                "name": "%s",
                "description": "%s",
                "url": "%s%s"
            },
            %s]
            """.formatted(
                mJson(prefix + ".webPageName"),
                mJson(prefix + ".webPageDescription"),
                baseUrl, path,
                breadcrumbJsonLd(m(breadcrumbKey), path)
            );

        return SeoMetadata.builder()
            .title(m(prefix + ".title"))
            .description(m(prefix + ".description"))
            .keywords(m(prefix + ".keywords"))
            .robots("index, follow")
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogTitle(m(prefix + ".ogTitle"))
            .ogDescription(m(prefix + ".ogDescription"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            // privacy/terms 는 PP-Full 의 "행동 목적 화면" 보수적 해석에 따라 광고 OFF.
            .adsEnabled(false)
            .hreflangEnabled(true)
            .build();
    }

    /** FAQ 독립 페이지 (FAQPage 스키마). */
    public SeoMetadata getFaqSeo() {
        String path = "/faq";
        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "FAQPage",
                "mainEntity": [
                    %s
                ]
            },
            %s]
            """.formatted(
                // 화면 FAQ 와 같은 faq.* 키 — 구조화 데이터 문구가 가시 콘텐츠와 어긋나지 않게
                buildFaqMainEntity(14, "faq"),
                breadcrumbJsonLd(m("seo.breadcrumb.faq"), path)
            );

        return SeoMetadata.builder()
            .title(m("seo.faq.title"))
            .description(m("seo.faq.description"))
            .keywords(m("seo.faq.keywords"))
            .robots("index, follow")
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogTitle(m("seo.faq.ogTitle"))
            .ogDescription(m("seo.faq.ogDescription"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(true)
            .hreflangEnabled(true)
            .build();
    }

    /** FAQPage.mainEntity 배열 본문을 빌드한다 (공통). */
    private String buildFaqMainEntity(int count, String prefix) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            sb.append("""
                {
                    "@type": "Question",
                    "name": "%s",
                    "acceptedAnswer": {
                        "@type": "Answer",
                        "text": "%s"
                    }
                }""".formatted(
                    mJson(prefix + ".q" + i),
                    mJson(prefix + ".a" + i)
                ));
            if (i < count) sb.append(",\n            ");
        }
        return sb.toString();
    }

    /** 모임 도구 허브 (/tools) — 도구 4종 CollectionPage. 허브 페이지라 광고 OFF, KO 단독 색인 (ADR common/seo/0020). */
    public SeoMetadata getToolsIndexSeo() {
        String path = "/tools";
        List<String[]> tools = List.of(
                new String[] {"date-diff", "seo.dateDiff.appName"},
                new String[] {"korean-holidays", "seo.koreanHolidays.appName"},
                new String[] {"d-day", "seo.dDay.appName"},
                new String[] {"split-bill", "seo.splitBill.appName"}
        );
        StringBuilder itemsJson = new StringBuilder();
        for (int i = 0; i < tools.size(); i++) {
            String[] tool = tools.get(i);
            itemsJson.append("""
                {
                    "@type": "ListItem",
                    "position": %d,
                    "name": "%s",
                    "item": "%s/tools/%s"
                }""".formatted(i + 1, mJson(tool[1]), baseUrl, tool[0]));
            if (i < tools.size() - 1) itemsJson.append(",\n            ");
        }

        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "CollectionPage",
                "name": "%s",
                "description": "%s",
                "url": "%s/tools",
                "mainEntity": {
                    "@type": "ItemList",
                    "itemListElement": [
                        %s
                    ]
                }
            },
            %s]
            """.formatted(
                mJson("seo.breadcrumb.tools"),
                mJson("seo.tools.description"),
                baseUrl,
                itemsJson,
                breadcrumbJsonLd(m("seo.breadcrumb.tools"), path)
            );

        return SeoMetadata.builder()
            .title(m("seo.tools.title"))
            .description(m("seo.tools.description"))
            .keywords(m("seo.tools.keywords"))
            .robots(koOnlyRobots())
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogTitle(m("seo.tools.title"))
            .ogDescription(m("seo.tools.description"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(false)
            .hreflangEnabled(false)
            .build();
    }

    /** 날짜 계산기 도구 (/tools/date-diff). */
    public SeoMetadata getDateDiffSeo() {
        return buildToolSeo("date-diff", "seo.dateDiff", "seo.breadcrumb.dateDiff",
                "tool.datediff.section.faq", DATE_DIFF_FAQ_COUNT);
    }

    /** 한국 공휴일·황금연휴 연차 계산기 (/tools/korean-holidays). */
    public SeoMetadata getKoreanHolidaysSeo() {
        return buildToolSeo("korean-holidays", "seo.koreanHolidays", "seo.breadcrumb.koreanHolidays");
    }

    /** D-Day·기념일·모임 준비 역산 계산기 (/tools/d-day). */
    public SeoMetadata getDDaySeo() {
        return buildToolSeo("d-day", "seo.dDay", "seo.breadcrumb.dDay", "tool.dday.faq", D_DAY_FAQ_COUNT);
    }

    /** 모임 회비·더치페이 정산기 (/tools/split-bill). */
    public SeoMetadata getSplitBillSeo() {
        return buildToolSeo("split-bill", "seo.splitBill", "seo.breadcrumb.splitBill",
                "tool.split.faq", SPLIT_BILL_FAQ_COUNT);
    }

    /** 개별 유틸리티 도구 공통 SEO 빌더 — WebApplication + 홈→도구→현재 3단계 BreadcrumbList, KO 단독 색인. */
    private SeoMetadata buildToolSeo(String slug, String prefix, String breadcrumbKey) {
        return buildToolSeo(slug, prefix, breadcrumbKey, null, 0);
    }

    /**
     * faqPrefix 가 있으면 화면 FAQ(q1~qN)와 같은 메시지 키로 FAQPage 를 배열 끝에 붙인다 — 화면과 구조화 데이터가
     * 어긋나지 않는다 (ADR common/seo/0022 의 가이드 방식을 도구로 확장, ADR common/seo/0023).
     */
    private SeoMetadata buildToolSeo(String slug, String prefix, String breadcrumbKey, String faqPrefix, int faqCount) {
        String path = "/tools/" + slug;
        String faqJsonLd = faqPrefix == null ? "" : """
            ,
            {
                "@context": "https://schema.org",
                "@type": "FAQPage",
                "mainEntity": [
                    %s
                ]
            }""".formatted(buildFaqMainEntity(faqCount, faqPrefix));
        String jsonLd = """
            [{
                "@context": "https://schema.org",
                "@type": "WebApplication",
                "name": "%s",
                "description": "%s",
                "url": "%s%s",
                "applicationCategory": "UtilitiesApplication",
                "operatingSystem": "All",
                "offers": {
                    "@type": "Offer",
                    "price": "0",
                    "priceCurrency": "%s"
                },
                "inLanguage": "%s"
            },
            %s%s]
            """.formatted(
                mJson(prefix + ".appName"),
                mJson(prefix + ".appDescription"),
                baseUrl, path,
                priceCurrency(),
                inLanguage(),
                breadcrumbJsonLd(m("seo.breadcrumb.tools"), "/tools", m(breadcrumbKey), path),
                faqJsonLd
            );

        return SeoMetadata.builder()
            .title(m(prefix + ".title"))
            .description(m(prefix + ".description"))
            .keywords(m(prefix + ".keywords"))
            .robots(koOnlyRobots())
            .canonical(currentCanonical(path))
            .canonicalKo(canonicalKo(path))
            .canonicalEn(canonicalEn(path))
            .ogType("website")
            .ogTitle(m(prefix + ".ogTitle"))
            .ogDescription(m(prefix + ".ogDescription"))
            .ogImage(baseUrl + DEFAULT_OG_IMAGE)
            .ogLocale(ogLocale())
            .jsonLd(jsonLd)
            .adsEnabled(!isEnglish())
            .hreflangEnabled(false)
            .build();
    }
}
