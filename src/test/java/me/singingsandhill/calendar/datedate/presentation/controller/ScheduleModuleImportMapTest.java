package me.singingsandhill.calendar.datedate.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import me.singingsandhill.calendar.datedate.application.service.ScheduleService;

/**
 * 2026-12-27 배포 직후 장애: main.js 만 해시 주소이고 하위 모듈은 해시 없이 7일 캐시돼,
 * 옛 timeslots.js 와 새 edit.js 가 섞여 달력·투표가 비었다. 모든 하위 모듈이 해시 주소로 매핑돼야 한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ScheduleModuleImportMapTest {

    private static final Pattern IMPORT_MAP =
            Pattern.compile("<script type=\"importmap\">(.*?)</script>", Pattern.DOTALL);

    @Autowired MockMvc mockMvc;
    @Autowired ScheduleService scheduleService;

    @Test
    @DisplayName("js/schedule 의 모든 하위 모듈이 import map 에서 해시 주소로 매핑되고, main.js 보다 앞에 온다")
    void everyModuleIsMappedToVersionedUrl() throws Exception {
        scheduleService.createSchedule("importmap-owner", 2025, 12, null);
        String html = mockMvc.perform(get("/importmap-owner/2025/12"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Matcher matcher = IMPORT_MAP.matcher(html);
        assertThat(matcher.find()).as("import map").isTrue();
        assertThat(matcher.start()).isLessThan(html.indexOf("<script type=\"module\""));
        String importMap = matcher.group(1).replace("\\/", "/");

        Resource[] modules = new PathMatchingResourcePatternResolver()
                .getResources("classpath:/static/js/schedule/*.js");
        assertThat(modules).hasSizeGreaterThan(1);
        for (Resource module : modules) {
            String name = module.getFilename().replace(".js", "");
            if (name.equals("main")) {
                continue;
            }
            assertThat(importMap).containsPattern(
                    "\"/js/schedule/" + name + "\\.js\": \"/js/schedule/" + name + "-[0-9a-f]{32}\\.js\"");
        }
    }
}
