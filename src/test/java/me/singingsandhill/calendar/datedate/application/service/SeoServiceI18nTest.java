package me.singingsandhill.calendar.datedate.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import me.singingsandhill.calendar.common.presentation.dto.SeoMetadata;
import me.singingsandhill.calendar.datedate.domain.guide.GuideSlug;
import me.singingsandhill.calendar.datedate.domain.guide.GuideSlugs;
import me.singingsandhill.calendar.datedate.domain.usecase.UseCaseSlugs;

/**
 * {@link SeoService} 가 한국어/영어 로케일에서 올바른 메타데이터와 JSON-LD 를 빌드하는지 검증.
 */
class SeoServiceI18nTest {

    private static final String BASE_URL = "https://example.test";

    private SeoService service;
    private ObjectMapper json;

    @BeforeEach
    void setUp() {
        MessageSource messageSource = buildMessageSource();
        service = new SeoService(messageSource);
        ReflectionTestUtils.setField(service, "baseUrl", BASE_URL);
        json = new ObjectMapper();
    }

    @AfterEach
    void tearDown() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static MessageSource buildMessageSource() {
        ReloadableResourceBundleMessageSource ms = new ReloadableResourceBundleMessageSource();
        ms.setBasename("classpath:messages");
        ms.setDefaultEncoding("UTF-8");
        ms.setFallbackToSystemLocale(false);
        return ms;
    }

    // ===== 홈 =====

    @Test
    @DisplayName("홈 SEO — 한국어 로케일은 한국어, 영어 로케일은 영어로 렌더링된다")
    void homeSeo_localized() {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        SeoMetadata ko = service.getHomeSeo();
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        SeoMetadata en = service.getHomeSeo();

        assertThat(ko.title()).contains("약속 잡기");
        assertThat(en.title()).contains("Group Scheduling");
        assertThat(ko.description()).isNotEqualTo(en.description());
        assertThat(ko.ogLocale()).isEqualTo("ko_KR");
        assertThat(en.ogLocale()).isEqualTo("en_US");
    }

    @Test
    @DisplayName("홈 SEO — canonical 은 로케일에 따라 다르고 ?lang=en 플래그가 영어에만 붙는다")
    void homeSeo_canonicalPerLocale() {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        SeoMetadata ko = service.getHomeSeo();
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        SeoMetadata en = service.getHomeSeo();

        assertThat(ko.canonical()).isEqualTo(BASE_URL + "/");
        assertThat(en.canonical()).isEqualTo(BASE_URL + "/?lang=en");
        assertThat(ko.canonicalKo()).isEqualTo(BASE_URL + "/");
        assertThat(ko.canonicalEn()).isEqualTo(BASE_URL + "/?lang=en");
        assertThat(en.canonicalKo()).isEqualTo(BASE_URL + "/");
        assertThat(en.canonicalEn()).isEqualTo(BASE_URL + "/?lang=en");
    }

    @Test
    @DisplayName("홈 JSON-LD 는 FAQPage 를 발행하지 않는다 — FAQPage 는 /faq 단독 (중복 구조화 데이터 해소)")
    void homeSeo_noFaqPage() {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        assertThat(service.getHomeSeo().jsonLd()).doesNotContain("FAQPage");
        assertThat(service.getFaqSeo().jsonLd()).contains("FAQPage");
    }

    @Test
    @DisplayName("홈 JSON-LD 는 양쪽 로케일 모두 유효 JSON 이며 WebSite/WebApplication 이 bilingual inLanguage 를 선언한다")
    void homeSeo_jsonLdValid() throws Exception {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        String koJsonLd = service.getHomeSeo().jsonLd();
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        String enJsonLd = service.getHomeSeo().jsonLd();

        // 양쪽 로케일 모두 유효한 JSON
        json.readTree(koJsonLd);
        json.readTree(enJsonLd);

        // WebSite 엔트리 존재 (Google entity graph / sitelinks search box 힌트)
        assertThat(koJsonLd).contains("\"@type\": \"WebSite\"");
        assertThat(enJsonLd).contains("\"@type\": \"WebSite\"");

        // WebApplication + WebSite 각각 inLanguage 배열로 ko-KR + en-US 동시 선언
        assertThat(koJsonLd).contains("\"inLanguage\": [\"ko-KR\", \"en-US\"]");
        assertThat(enJsonLd).contains("\"inLanguage\": [\"ko-KR\", \"en-US\"]");

        // 로케일에 따라 UI 텍스트 (appDescription) 는 여전히 다름
        assertThat(koJsonLd).contains("링크 하나로 날짜");
        assertThat(enJsonLd).contains("Pick a date");
    }

    // ===== Guide =====

    @Test
    @DisplayName("가이드 SEO — 로케일별 HowTo 단계 텍스트가 올바르게 렌더링된다")
    void guideSeo_localized() throws Exception {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        SeoMetadata ko = service.getGuideSeo();
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        SeoMetadata en = service.getGuideSeo();

        assertThat(ko.title()).contains("사용 가이드");
        assertThat(en.title()).contains("User Guide");
        json.readTree(ko.jsonLd());
        json.readTree(en.jsonLd());
        assertThat(en.jsonLd()).contains("How to Coordinate Group Schedules");
        assertThat(ko.jsonLd()).contains("DateDate로 여러명 약속 잡기");
    }

    @Test
    @DisplayName("가이드 HowTo 는 6단계이고 5단계는 시간 정하기다 (AdSense ② — 시간 투표 단계)")
    void guideHowToHasSixSteps() throws Exception {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        com.fasterxml.jackson.databind.JsonNode root = json.readTree(service.getGuideSeo().jsonLd());
        com.fasterxml.jackson.databind.JsonNode steps = root.get(0).get("step");
        assertThat(steps).hasSize(6);
        assertThat(steps.get(4).get("name").asText()).isEqualTo("시간 정하기");
        assertThat(steps.get(5).get("url").asText()).endsWith("/guide#step-6");
    }

    // ===== Use cases =====

    @Test
    @DisplayName("Use-case SEO — 슬러그별 단일 호출로 한/영 양쪽 콘텐츠 획득")
    void useCaseSeo_localized() throws Exception {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        SeoMetadata ko = service.getUseCaseSeo("friend-meetup");
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        SeoMetadata en = service.getUseCaseSeo("friend-meetup");

        assertThat(ko.title()).contains("친구 모임");
        assertThat(en.title()).contains("Friend Meetup");
        json.readTree(ko.jsonLd());
        json.readTree(en.jsonLd());
        assertThat(en.jsonLd()).contains("HowTo");
        assertThat(en.canonical()).endsWith("?lang=en");
    }

    // ===== FAQ =====

    @Test
    @DisplayName("FAQ SEO — FAQPage 스키마가 한/영 각각 6 questions 를 포함한다")
    void faqSeo_localized() throws Exception {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        String ko = service.getFaqSeo().jsonLd();
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        String en = service.getFaqSeo().jsonLd();

        json.readTree(ko);
        json.readTree(en);
        assertThat(ko).contains("DateDate는 무료인가요?");
        assertThat(en).contains("Is DateDate free?");
    }

    // ===== Noindex 페이지 =====

    @Test
    @DisplayName("Dashboard/Schedule 은 noindex 이며 hreflang 을 발행하지 않는다")
    void noindexPages_hreflangDisabled() {
        LocaleContextHolder.setLocale(Locale.KOREAN);

        SeoMetadata dashboard = service.getDashboardSeo("alice");
        SeoMetadata schedule = service.getScheduleSeo("alice", 2026, 4);

        assertThat(dashboard.robots()).isEqualTo("noindex, nofollow");
        assertThat(dashboard.hreflangEnabled()).isFalse();
        assertThat(schedule.robots()).isEqualTo("noindex, nofollow");
        assertThat(schedule.hreflangEnabled()).isFalse();
    }

    @Test
    @DisplayName("Schedule SEO — 연도/월 플레이스홀더가 천 단위 구분자 없이 렌더링된다")
    void scheduleSeo_yearNotGrouped() {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        SeoMetadata ko = service.getScheduleSeo("alice", 2026, 5);
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        SeoMetadata en = service.getScheduleSeo("alice", 2026, 5);

        assertThat(ko.title()).contains("2026년 5월").doesNotContain("2,026");
        assertThat(en.title()).contains("2026/5 Schedule").doesNotContain("2,026");
        assertThat(ko.description()).contains("2026년 5월").doesNotContain("2,026");
        assertThat(en.description()).contains("2026/5").doesNotContain("2,026");
    }

    @Test
    @DisplayName("Dashboard SEO — ownerId 플레이스홀더가 치환되어 제목에 반영된다")
    void dashboardSeo_ownerIdPlaceholder() {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        SeoMetadata ko = service.getDashboardSeo("alice");
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        SeoMetadata en = service.getDashboardSeo("alice");

        assertThat(ko.title()).contains("alice");
        assertThat(en.title()).contains("alice");
        assertThat(ko.title()).contains("대시보드");
        assertThat(en.title()).contains("Dashboard");
    }

    @Test
    @DisplayName("Recap 공유 SEO — canonical(=og:url) 이 토큰을 포함하며 noindex 는 유지된다")
    void recapShareSeo_canonicalIncludesToken() {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        SeoMetadata seo = service.getRecapShareSeo("지수", 2026, "abc-token");

        // head.html 이 canonical 을 og:url 로도 사용한다 — 토큰이 빠지면 핸들러 없는 404 URL 을 가리킨다.
        assertThat(seo.canonical()).isEqualTo(BASE_URL + "/recap/share/abc-token");
        assertThat(seo.canonicalKo()).isEqualTo(BASE_URL + "/recap/share/abc-token");
        assertThat(seo.canonicalEn()).isEqualTo(BASE_URL + "/recap/share/abc-token?lang=en");

        // 개인 데이터 페이지 정책 (ADR datedate/domain/0005) 동시 고정
        assertThat(seo.robots()).isEqualTo("noindex, nofollow");
        assertThat(seo.hreflangEnabled()).isFalse();
        assertThat(seo.adsEnabled()).isFalse();
    }

    // ===== 공개 SEO 페이지 — 양방향 코어 6페이지 vs KO 단독 색인 콘텐츠·도구 페이지 (ADR common/seo/0016) =====

    @Test
    @DisplayName("코어 7페이지(/, /guide, /about, /contact, /privacy, /terms, /faq)는 한/영 양쪽에서 index + hreflangEnabled=true 다")
    void coreSixPages_bilingualIndexableWithHreflang() {
        for (Locale locale : new Locale[] { Locale.KOREAN, Locale.ENGLISH }) {
            LocaleContextHolder.setLocale(locale);

            List<SeoMetadata> corePages = List.of(
                service.getHomeSeo(),
                service.getGuideSeo(),
                service.getAboutSeo(),
                service.getContactSeo(),
                service.getPrivacySeo(),
                service.getTermsSeo(),
                service.getFaqSeo());

            for (SeoMetadata seo : corePages) {
                assertThat(seo.hreflangEnabled()).as("[%s] %s", locale, seo.canonical()).isTrue();
                assertThat(seo.canonicalKo()).isNotNull().doesNotContain("lang=en");
                assertThat(seo.canonicalEn()).isNotNull().endsWith("?lang=en");
                assertThat(seo.robots()).as("[%s] %s", locale, seo.canonical()).isEqualTo("index, follow");
            }
        }
    }

    @Test
    @DisplayName("콘텐츠·도구 페이지(/guides*, /use-cases*, /tools*, /insights/trends)는 KO 만 색인·EN 은 noindex 이며 양 로케일 모두 hreflangEnabled=false 다")
    void koOnlyContentPages_noindexInEnglish_noHreflang() {
        for (Locale locale : new Locale[] { Locale.KOREAN, Locale.ENGLISH }) {
            LocaleContextHolder.setLocale(locale);
            boolean isEn = Locale.ENGLISH.equals(locale);

            List<SeoMetadata> koOnlyPages = new ArrayList<>(List.of(
                service.getInsightsTrendsSeo(true),
                service.getToolsIndexSeo(),
                service.getDateDiffSeo(),
                service.getKoreanHolidaysSeo(),
                service.getDDaySeo(),
                service.getSplitBillSeo(),
                service.getUseCasesIndexSeo(),
                service.getGuidesIndexSeo()));
            for (String slug : UseCaseSlugs.ALL) {
                koOnlyPages.add(service.getUseCaseSeo(slug));
            }
            for (GuideSlug g : GuideSlugs.ALL) {
                koOnlyPages.add(service.getGuideArticleSeo(g.slug()));
            }

            for (SeoMetadata seo : koOnlyPages) {
                assertThat(seo.hreflangEnabled())
                    .as("[%s] %s — noindex EN URL 을 가리키는 hreflang 금지", locale, seo.canonical())
                    .isFalse();
                assertThat(seo.robots())
                    .as("[%s] %s robots", locale, seo.canonical())
                    .isEqualTo(isEn ? "noindex, follow" : "index, follow");
                if (isEn) {
                    assertThat(seo.canonical()).endsWith("?lang=en");
                    assertThat(seo.adsEnabled())
                        .as("EN noindex 페이지 광고 비활성: %s", seo.canonical())
                        .isFalse();
                } else {
                    assertThat(seo.canonical()).doesNotContain("lang=en");
                }
            }
        }
    }

    // ===== 광고 게재 정책 =====

    @Test
    @DisplayName("광고 게재 정책 — KO 콘텐츠 페이지만 adsEnabled=true, 홈·about·privacy·terms·허브·EN noindex 는 false 다 (ADR common/seo/0010, 0016)")
    void adsPolicy_perPage() {
        LocaleContextHolder.setLocale(Locale.KOREAN);

        // 광고 금지 페이지 — 문서화된 정책(홈 CTA 우선, about/contact/privacy/terms 행동 목적 화면)과 코드 고정
        assertThat(service.getHomeSeo().adsEnabled()).isFalse();
        assertThat(service.getAboutSeo().adsEnabled()).isFalse();
        assertThat(service.getContactSeo().adsEnabled()).isFalse();
        assertThat(service.getUpdatesSeo().adsEnabled()).isFalse();
        assertThat(service.getPrivacySeo().adsEnabled()).isFalse();
        assertThat(service.getTermsSeo().adsEnabled()).isFalse();
        // 허브(내비게이션 페이지)도 광고 없음 — 콘텐츠 없는 화면에 광고 금지
        assertThat(service.getToolsIndexSeo().adsEnabled()).isFalse();
        assertThat(service.getUseCasesIndexSeo().adsEnabled()).isFalse();
        assertThat(service.getGuidesIndexSeo().adsEnabled()).isFalse();

        // 광고 게재 페이지 — 콘텐츠·도구 페이지 한정
        assertThat(service.getGuideSeo().adsEnabled()).isTrue();
        assertThat(service.getFaqSeo().adsEnabled()).isTrue();
        assertThat(service.getDateDiffSeo().adsEnabled()).isTrue();
        assertThat(service.getKoreanHolidaysSeo().adsEnabled()).isTrue();
        assertThat(service.getDDaySeo().adsEnabled()).isTrue();
        assertThat(service.getSplitBillSeo().adsEnabled()).isTrue();
        for (String slug : UseCaseSlugs.ALL) {
            assertThat(service.getUseCaseSeo(slug).adsEnabled()).isTrue();
        }
        for (GuideSlug g : GuideSlugs.ALL) {
            assertThat(service.getGuideArticleSeo(g.slug()).adsEnabled()).isTrue();
        }

        // insights 는 데이터 유무 + 로케일 가드
        assertThat(service.getInsightsTrendsSeo(true).adsEnabled()).isTrue();
        assertThat(service.getInsightsTrendsSeo(false).adsEnabled()).isFalse();

        // EN 로케일: 코어 /guide·/faq 는 유지, KO-only 콘텐츠·도구 페이지는 noindex 와 함께 광고 OFF
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        assertThat(service.getGuideSeo().adsEnabled()).isTrue();
        assertThat(service.getFaqSeo().adsEnabled()).isTrue();
        assertThat(service.getDateDiffSeo().adsEnabled()).isFalse();
        assertThat(service.getKoreanHolidaysSeo().adsEnabled()).isFalse();
        assertThat(service.getDDaySeo().adsEnabled()).isFalse();
        assertThat(service.getSplitBillSeo().adsEnabled()).isFalse();
        assertThat(service.getInsightsTrendsSeo(true).adsEnabled()).isFalse();
        assertThat(service.getUseCaseSeo("friend-meetup").adsEnabled()).isFalse();
        assertThat(service.getGuideArticleSeo("last-minute-cancellation-etiquette").adsEnabled()).isFalse();
    }

    // ===== 메타 디스크립션 길이 =====

    @Test
    @DisplayName("색인 대상 페이지의 메타 디스크립션은 한/영 모두 120~160자다 (검색엔진 '너무 짧음' 권고 방지)")
    void indexablePages_descriptionLengthInRange() {
        Locale[] locales = { Locale.KOREAN, Locale.ENGLISH };
        for (Locale locale : locales) {
            LocaleContextHolder.setLocale(locale);

            List<SeoMetadata> pages = new ArrayList<>(List.of(
                service.getHomeSeo(),
                service.getGuideSeo(),
                service.getInsightsTrendsSeo(true),
                service.getAboutSeo(),
                service.getContactSeo(),
                service.getUpdatesSeo(),
                service.getPrivacySeo(),
                service.getTermsSeo(),
                service.getFaqSeo(),
                service.getToolsIndexSeo(),
                service.getDateDiffSeo(),
                service.getKoreanHolidaysSeo(),
                service.getDDaySeo(),
                service.getSplitBillSeo(),
                service.getUseCasesIndexSeo(),
                service.getGuidesIndexSeo()));
            for (String slug : UseCaseSlugs.ALL) {
                pages.add(service.getUseCaseSeo(slug));
            }
            for (GuideSlug g : GuideSlugs.ALL) {
                pages.add(service.getGuideArticleSeo(g.slug()));
            }

            for (SeoMetadata seo : pages) {
                assertThat(seo.description())
                    .as("[%s] %s description: %s", locale, seo.canonical(), seo.description())
                    .hasSizeBetween(120, 160);
            }
        }
    }

    // ===== Guide Article JSON-LD 날짜 SSOT =====

    @Test
    @DisplayName("Guide Article JSON-LD — datePublished/dateModified 가 GuideSlugs SSOT 와 일치한다")
    void guideArticleSeo_articleJsonLdDatesFromSsot() throws Exception {
        LocaleContextHolder.setLocale(Locale.KOREAN);
        for (GuideSlug g : GuideSlugs.ALL) {
            JsonNode root = json.readTree(service.getGuideArticleSeo(g.slug()).jsonLd());
            JsonNode article = null;
            for (JsonNode node : root) {
                if ("Article".equals(node.path("@type").asText())) {
                    article = node;
                }
            }
            assertThat(article).as(g.slug() + " 의 Article 노드").isNotNull();
            assertThat(article.path("datePublished").asText()).isEqualTo(g.published().toString());
            assertThat(article.path("dateModified").asText()).isEqualTo(g.modified().toString());
            assertThat(article.path("mainEntityOfPage").path("@id").asText())
                    .isEqualTo(BASE_URL + "/guides/" + g.slug());
            assertThat(article.path("author").path("@type").asText()).isEqualTo("Organization");
        }
    }

    @Test
    @DisplayName("Guide Article JSON-LD — image 는 공용 og-image 대신 기사별 로케일 WebP 스크린샷을 쓰고 og:image 는 기본 카드를 유지한다")
    void guideArticleSeo_articleJsonLdUsesPerGuideWebpImage() throws Exception {
        for (Locale locale : new Locale[] { Locale.KOREAN, Locale.ENGLISH }) {
            LocaleContextHolder.setLocale(locale);
            String langDir = Locale.ENGLISH.equals(locale) ? "en" : "ko";
            java.util.Set<String> distinctImages = new java.util.HashSet<>();

            for (GuideSlug g : GuideSlugs.ALL) {
                SeoMetadata seo = service.getGuideArticleSeo(g.slug());
                assertThat(seo.ogImage())
                        .as("[%s] %s og:image 는 기본 1200x630 카드 유지", locale, g.slug())
                        .isEqualTo(BASE_URL + "/og-image.jpg");

                JsonNode root = json.readTree(seo.jsonLd());
                JsonNode article = null;
                for (JsonNode node : root) {
                    if ("Article".equals(node.path("@type").asText())) {
                        article = node;
                    }
                }
                assertThat(article).as(g.slug() + " 의 Article 노드").isNotNull();

                String imageUrl = article.path("image").asText();
                assertThat(imageUrl)
                        .as("[%s] %s Article JSON-LD image", locale, g.slug())
                        .startsWith(BASE_URL + "/image/guide/" + langDir + "/")
                        .endsWith(".webp")
                        .doesNotEndWith("/og-image.jpg");
                distinctImages.add(imageUrl);
            }

            assertThat(distinctImages.size())
                    .as("[%s] 기사별 Article JSON-LD image 가 단일 이미지로 중복되지 않아야 한다", locale)
                    .isGreaterThanOrEqualTo(4);
        }
    }

    // ===== 모든 공개 페이지 JSON-LD 유효성 =====

    @Test
    @DisplayName("모든 JSON-LD 페이지는 한/영 양쪽에서 유효한 JSON 이다 (아포스트로피 이스케이프 포함)")
    void allJsonLd_validJsonBothLocales() throws Exception {
        Locale[] locales = { Locale.KOREAN, Locale.ENGLISH };
        for (Locale locale : locales) {
            LocaleContextHolder.setLocale(locale);
            json.readTree(service.getHomeSeo().jsonLd());
            json.readTree(service.getGuideSeo().jsonLd());
            json.readTree(service.getInsightsTrendsSeo(true).jsonLd());
            json.readTree(service.getAboutSeo().jsonLd());
            json.readTree(service.getContactSeo().jsonLd());
            json.readTree(service.getUpdatesSeo().jsonLd());
            json.readTree(service.getPrivacySeo().jsonLd());
            json.readTree(service.getTermsSeo().jsonLd());
            json.readTree(service.getFaqSeo().jsonLd());
            json.readTree(service.getToolsIndexSeo().jsonLd());
            json.readTree(service.getDateDiffSeo().jsonLd());
            json.readTree(service.getKoreanHolidaysSeo().jsonLd());
            json.readTree(service.getDDaySeo().jsonLd());
            json.readTree(service.getSplitBillSeo().jsonLd());
            json.readTree(service.getUseCasesIndexSeo().jsonLd());
            json.readTree(service.getGuidesIndexSeo().jsonLd());
            for (GuideSlug g : GuideSlugs.ALL) {
                json.readTree(service.getGuideArticleSeo(g.slug()).jsonLd());
            }
            json.readTree(service.getUseCaseSeo("friend-meetup").jsonLd());
            json.readTree(service.getUseCaseSeo("team-meeting").jsonLd());
            json.readTree(service.getUseCaseSeo("travel-planning").jsonLd());
            json.readTree(service.getUseCaseSeo("study-group").jsonLd());
        }
    }

    // ===== BreadcrumbList 규격 =====

    @Test
    @DisplayName("모든 BreadcrumbList 의 ListItem 은 item URL 을 갖는다 (GSC \"'item' 입력란이 누락되었습니다\" 방지)")
    void breadcrumbList_everyItemHasUrl() throws Exception {
        Locale[] locales = { Locale.KOREAN, Locale.ENGLISH };
        for (Locale locale : locales) {
            LocaleContextHolder.setLocale(locale);

            List<SeoMetadata> pages = new ArrayList<>(List.of(
                service.getHomeSeo(),
                service.getGuideSeo(),
                service.getInsightsTrendsSeo(true),
                service.getAboutSeo(),
                service.getContactSeo(),
                service.getUpdatesSeo(),
                service.getPrivacySeo(),
                service.getTermsSeo(),
                service.getFaqSeo(),
                service.getToolsIndexSeo(),
                service.getDateDiffSeo(),
                service.getKoreanHolidaysSeo(),
                service.getDDaySeo(),
                service.getSplitBillSeo(),
                service.getUseCasesIndexSeo(),
                service.getGuidesIndexSeo()));
            for (String slug : UseCaseSlugs.ALL) {
                pages.add(service.getUseCaseSeo(slug));
            }
            for (GuideSlug g : GuideSlugs.ALL) {
                pages.add(service.getGuideArticleSeo(g.slug()));
            }

            for (SeoMetadata seo : pages) {
                assertBreadcrumbItemsComplete(locale, seo);
            }
        }
    }

    /**
     * BreadcrumbList 의 모든 {@code ListItem} 이 {@code name} + 절대 URL {@code item} 을 갖고
     * {@code position} 이 1 부터 연속인지 검증한다.
     *
     * <p>Google 규격은 <em>마지막을 제외한</em> 항목에만 {@code item} 을 요구하지만, 여기서는 마지막까지
     * 전부 확인한다 — 계층이 하나 늘어나는 순간 기존 마지막 항목이 중간이 되어 곧바로 오류가 되기 때문이다.
     */
    private void assertBreadcrumbItemsComplete(Locale locale, SeoMetadata seo) throws Exception {
        JsonNode root = json.readTree(seo.jsonLd());
        assertThat(root.isArray())
            .as("[%s] %s — jsonLd 는 최상위 배열이어야 한다", locale, seo.canonical())
            .isTrue();

        int breadcrumbCount = 0;
        for (JsonNode node : root) {
            if (!"BreadcrumbList".equals(node.path("@type").asText())) {
                continue;
            }
            breadcrumbCount++;

            JsonNode elements = node.path("itemListElement");
            assertThat(elements.isArray())
                .as("[%s] %s — itemListElement 는 배열이어야 한다", locale, seo.canonical())
                .isTrue();

            int expectedPosition = 1;
            for (JsonNode element : elements) {
                String where = "[%s] %s position=%d".formatted(locale, seo.canonical(), expectedPosition);

                assertThat(element.path("position").asInt())
                    .as("%s — position 은 1 부터 연속이어야 한다", where)
                    .isEqualTo(expectedPosition);
                assertThat(element.path("name").asText())
                    .as("%s — name 누락", where)
                    .isNotBlank();
                assertThat(element.path("item").asText())
                    .as("%s — item 누락 (Google 리치 결과에서 제외됨)", where)
                    .isNotBlank()
                    .startsWith(BASE_URL);

                expectedPosition++;
            }
        }

        assertThat(breadcrumbCount)
            .as("[%s] %s — BreadcrumbList 가 없다", locale, seo.canonical())
            .isEqualTo(1);
    }

    @Test
    @DisplayName("활용 사례·모임 노하우·도구 상세는 홈 → 허브 → 페이지 3단계 BreadcrumbList 를 낸다 (ADR common/seo/0012, 0020)")
    void breadcrumbList_useCaseAndGuideArticlesIncludeHub() throws Exception {
        MessageSource messageSource = buildMessageSource();
        Locale[] locales = { Locale.KOREAN, Locale.ENGLISH };
        for (Locale locale : locales) {
            LocaleContextHolder.setLocale(locale);
            String useCasesHub = messageSource.getMessage("seo.breadcrumb.useCases", null, locale);
            String guidesHub = messageSource.getMessage("seo.breadcrumb.guides", null, locale);
            String toolsHub = messageSource.getMessage("seo.breadcrumb.tools", null, locale);

            for (String slug : UseCaseSlugs.ALL) {
                assertHubCrumb(locale, service.getUseCaseSeo(slug),
                        useCasesHub, "/use-cases", "/use-cases/" + slug);
            }
            for (GuideSlug g : GuideSlugs.ALL) {
                assertHubCrumb(locale, service.getGuideArticleSeo(g.slug()),
                        guidesHub, "/guides", "/guides/" + g.slug());
            }
            assertHubCrumb(locale, service.getDateDiffSeo(), toolsHub, "/tools", "/tools/date-diff");
            assertHubCrumb(locale, service.getKoreanHolidaysSeo(), toolsHub, "/tools", "/tools/korean-holidays");
            assertHubCrumb(locale, service.getDDaySeo(), toolsHub, "/tools", "/tools/d-day");
            assertHubCrumb(locale, service.getSplitBillSeo(), toolsHub, "/tools", "/tools/split-bill");
        }
    }

    @Test
    @DisplayName("/insights/trends BreadcrumbList 의 현재 페이지 이름은 화면 브레드크럼과 같다")
    void breadcrumbList_insightsNameMatchesVisibleBreadcrumb() throws Exception {
        MessageSource messageSource = buildMessageSource();
        for (Locale locale : new Locale[] { Locale.KOREAN, Locale.ENGLISH }) {
            LocaleContextHolder.setLocale(locale);
            JsonNode elements = null;
            for (JsonNode node : json.readTree(service.getInsightsTrendsSeo(true).jsonLd())) {
                if ("BreadcrumbList".equals(node.path("@type").asText())) {
                    elements = node.path("itemListElement");
                }
            }
            assertThat(elements).as("[%s] BreadcrumbList 가 없다", locale).isNotNull();
            assertThat(elements.get(elements.size() - 1).path("name").asText()).as("[%s]", locale)
                .isEqualTo(messageSource.getMessage("insights.breadcrumb.current", null, locale));
        }
    }

    @Test
    @DisplayName("/faq FAQPage JSON-LD 는 화면의 faq.q1~q14/a1~a14 문구와 같다 (구조화 데이터 ↔ 가시 콘텐츠 일치)")
    void faqSeo_jsonLdMatchesVisibleFaq() throws Exception {
        MessageSource messageSource = buildMessageSource();
        for (Locale locale : new Locale[] { Locale.KOREAN, Locale.ENGLISH }) {
            LocaleContextHolder.setLocale(locale);
            JsonNode faqPage = null;
            for (JsonNode node : json.readTree(service.getFaqSeo().jsonLd())) {
                if ("FAQPage".equals(node.path("@type").asText())) {
                    faqPage = node;
                }
            }
            assertThat(faqPage).as("[%s] FAQPage 가 없다", locale).isNotNull();

            JsonNode questions = faqPage.path("mainEntity");
            assertThat(questions.size()).as("[%s] 화면 FAQ 14문항 전부", locale).isEqualTo(14);
            for (int i = 0; i < questions.size(); i++) {
                int n = i + 1;
                assertThat(questions.get(i).path("name").asText()).as("[%s] q%d", locale, n)
                    .isEqualTo(messageSource.getMessage("faq.q" + n, null, locale));
                assertThat(questions.get(i).path("acceptedAnswer").path("text").asText()).as("[%s] a%d", locale, n)
                    .isEqualTo(messageSource.getMessage("faq.a" + n, null, locale));
            }
        }
    }

    @Test
    @DisplayName("WebApplication JSON-LD 의 applicationCategory 는 Google 지원 값이다")
    void webApplicationJsonLd_usesSupportedCategory() throws Exception {
        // developers.google.com/search/docs/appearance/structured-data/software-app (2026-09-24 조회)
        List<String> supported = List.of(
            "GameApplication", "SocialNetworkingApplication", "TravelApplication", "ShoppingApplication",
            "SportsApplication", "LifestyleApplication", "BusinessApplication", "DesignApplication",
            "DeveloperApplication", "DriverApplication", "EducationalApplication", "HealthApplication",
            "FinanceApplication", "SecurityApplication", "BrowserApplication", "CommunicationApplication",
            "DesktopEnhancementApplication", "EntertainmentApplication", "MultimediaApplication",
            "HomeApplication", "UtilitiesApplication", "ReferenceApplication");
        for (Locale locale : new Locale[] { Locale.KOREAN, Locale.ENGLISH }) {
            LocaleContextHolder.setLocale(locale);
            for (SeoMetadata seo : List.of(
                    service.getHomeSeo(),
                    service.getDateDiffSeo(),
                    service.getKoreanHolidaysSeo(),
                    service.getDDaySeo(),
                    service.getSplitBillSeo())) {
                for (JsonNode node : json.readTree(seo.jsonLd())) {
                    if ("WebApplication".equals(node.path("@type").asText())) {
                        assertThat(node.path("applicationCategory").asText())
                            .as("[%s] %s", locale, seo.canonical())
                            .isIn(supported);
                    }
                }
            }
        }
    }

    private void assertHubCrumb(Locale locale, SeoMetadata seo,
                                String hubName, String hubPath, String leafPath) throws Exception {
        JsonNode elements = null;
        for (JsonNode node : json.readTree(seo.jsonLd())) {
            if ("BreadcrumbList".equals(node.path("@type").asText())) {
                elements = node.path("itemListElement");
            }
        }
        String where = "[%s] %s".formatted(locale, leafPath);
        assertThat(elements).as("%s — BreadcrumbList 가 없다", where).isNotNull();
        assertThat(elements.size()).as("%s — 홈 → 허브 → 페이지 3단계", where).isEqualTo(3);
        assertThat(elements.get(0).path("item").asText()).as(where).isEqualTo(BASE_URL + "/");
        assertThat(elements.get(1).path("name").asText()).as("%s — 허브 이름", where).isEqualTo(hubName);
        assertThat(elements.get(1).path("item").asText()).as("%s — 허브 URL", where).isEqualTo(BASE_URL + hubPath);
        assertThat(elements.get(2).path("item").asText()).as("%s — 현재 페이지 URL", where).isEqualTo(BASE_URL + leafPath);
    }
}
