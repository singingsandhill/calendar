package me.singingsandhill.calendar.common.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * ADSENSE_CLIENT 만 활성화(슬롯 ID 미설정)했을 때의 안전 계약 가드.
 *
 * <p>운영 .env 에서 ADSENSE_CLIENT 만 켠 경우에도:
 * 1) adsbygoogle.js 는 콘텐츠·도구 상세 페이지(adsEnabled=true)에만 로드된다.
 * 2) 홈(/), 신뢰·정책 페이지, 허브, UGC 페이지에는 adsbygoogle.js 가 로드되지 않는다.
 * 3) 슬롯 ID 가 비어 있으므로 어떤 페이지에도 placeholder <ins class="adsbygoogle"> DOM 이 렌더되지 않는다.
 */
@SpringBootTest(properties = "adsense.client=ca-pub-7334667748813914")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdsenseClientActivationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("ADSENSE_CLIENT 만 활성 시 콘텐츠·도구 페이지만 adsbygoogle.js 를 로드하고 placeholder <ins> 는 렌더하지 않는다")
    void contentPagesLoadScriptWithoutPlaceholderSlots() throws Exception {
        for (String path : List.of(
                "/guide",
                "/faq",
                "/guides/how-to-pick-a-date",
                "/use-cases/friend-meetup",
                "/tools/date-diff",
                "/tools/korean-holidays",
                "/tools/d-day",
                "/tools/split-bill")) {
            String html = mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString();
            assertThat(html).as("%s loads adsbygoogle.js", path)
                    .contains("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js?client=ca-pub-7334667748813914");
            assertThat(html).as("%s renders no placeholder <ins> while slot IDs are empty", path)
                    .doesNotContain("<ins class=\"adsbygoogle\"");
        }
    }

    @Test
    @DisplayName("ADSENSE_CLIENT 활성 상태에서도 홈·정책·허브·UGC 페이지는 adsbygoogle.js 를 로드하지 않는다")
    void nonAdPagesNeverLoadAdsbygoogleScript() throws Exception {
        for (String path : List.of(
                "/",
                "/about",
                "/contact",
                "/privacy",
                "/terms",
                "/updates",
                "/guides",
                "/use-cases",
                "/tools",
                "/login",
                "/adsense-guard-owner/2026/12")) {
            String html = mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString();
            assertThat(html).as("%s must not load adsbygoogle.js", path)
                    .doesNotContain("adsbygoogle.js")
                    .doesNotContain("<ins class=\"adsbygoogle\"");
        }
    }
}
