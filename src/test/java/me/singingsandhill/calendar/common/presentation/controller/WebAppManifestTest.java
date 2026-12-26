package me.singingsandhill.calendar.common.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import jakarta.servlet.http.Cookie;

/** 홈 화면 설치용 매니페스트의 앱 이름과 아이콘 규격 가드. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WebAppManifestTest {

    @Autowired
    private MockMvc mockMvc;

    @ParameterizedTest
    @ValueSource(strings = {"ko", "en"})
    @DisplayName("앱 이름은 언어와 무관하게 DateDate")
    void appNameIsDateDate(String lang) throws Exception {
        mockMvc.perform(get("/manifest.json").cookie(new Cookie("lang", lang)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("DateDate"))
                .andExpect(jsonPath("$.short_name").value("DateDate"));
    }

    @Test
    @DisplayName("일반용·마스크용 아이콘을 192·512 로 나눠 선언한다")
    void iconsAreDeclaredPerPurpose() throws Exception {
        mockMvc.perform(get("/manifest.json"))
                .andExpect(jsonPath("$.icons.length()").value(4))
                .andExpect(jsonPath("$.icons[?(@.purpose=='any' && @.sizes=='192x192')].src").value("/image/icons/icon-192.png"))
                .andExpect(jsonPath("$.icons[?(@.purpose=='any' && @.sizes=='512x512')].src").value("/image/icons/icon-512.png"))
                .andExpect(jsonPath("$.icons[?(@.purpose=='maskable' && @.sizes=='192x192')].src").value("/image/icons/icon-maskable-192.png"))
                .andExpect(jsonPath("$.icons[?(@.purpose=='maskable' && @.sizes=='512x512')].src").value("/image/icons/icon-maskable-512.png"));
    }

    @Test
    @DisplayName("러너 매니페스트는 97 Runners 이름·시작 주소·아이콘을 따로 갖는다")
    void runnersHasItsOwnManifest() throws Exception {
        mockMvc.perform(get("/runners/manifest.json").with(request -> {
                    request.setServerName("runners.datedate.site");
                    return request;
                }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("97 Runners"))
                .andExpect(jsonPath("$.short_name").value("97 Runners"))
                .andExpect(jsonPath("$.start_url").value("/runners"))
                .andExpect(jsonPath("$.scope").value("/runners"))
                .andExpect(jsonPath("$.icons.length()").value(4))
                .andExpect(jsonPath("$.icons[0].src").value("/image/icons/runners-icon-192.png"));
    }

    @ParameterizedTest
    @CsvSource({
            "/runners, /runners/manifest.json, 97 Runners, runners-apple-touch-icon",
            "/runners/members, /runners/manifest.json, 97 Runners, runners-apple-touch-icon",
            "/, /manifest.json, DateDate, /apple-touch-icon",
            "/runners/admin/login, /manifest.json, DateDate, /apple-touch-icon"
    })
    @DisplayName("페이지는 자기 사이트의 매니페스트·iOS 이름·아이콘을 연결한다")
    void pagesLinkTheirOwnManifest(String path, String manifest, String title, String touchIcon) throws Exception {
        String html = mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("<link rel=\"manifest\" href=\"" + manifest + "\"")
                .contains("name=\"apple-mobile-web-app-title\" content=\"" + title + "\"")
                .containsPattern("rel=\"apple-touch-icon\" sizes=\"180x180\" href=\"[^\"]*" + touchIcon);
    }

    @ParameterizedTest
    @CsvSource({
            "/image/icons/icon-192.png, 192, false",
            "/image/icons/icon-512.png, 512, false",
            "/image/icons/icon-maskable-192.png, 192, true",
            "/image/icons/icon-maskable-512.png, 512, true",
            "/apple-touch-icon.png, 180, true",
            "/image/icons/runners-icon-192.png, 192, true",
            "/image/icons/runners-icon-512.png, 512, true",
            "/image/icons/runners-icon-maskable-192.png, 192, true",
            "/image/icons/runners-icon-maskable-512.png, 512, true",
            "/image/icons/runners-apple-touch-icon.png, 180, true"
    })
    @DisplayName("아이콘은 선언한 크기의 PNG 이고, 마스크용·iOS 용은 모서리가 불투명하다")
    void iconFilesMatchDeclaration(String path, int size, boolean opaque) throws Exception {
        byte[] png = mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn().getResponse().getContentAsByteArray();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));

        assertThat(image.getWidth()).isEqualTo(size);
        assertThat(image.getHeight()).isEqualTo(size);
        assertThat(image.getRGB(0, 0) >>> 24).isEqualTo(opaque ? 255 : 0);
    }
}
