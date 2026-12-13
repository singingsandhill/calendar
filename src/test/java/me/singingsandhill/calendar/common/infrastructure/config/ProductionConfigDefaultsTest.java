package me.singingsandhill.calendar.common.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/**
 * 운영 기본 설정 회귀 가드 (ADR common/infrastructure/0005).
 *
 * <p>운영 환경(application.yaml 기본 문서)에서 Thymeleaf 템플릿 캐시가 꺼져 있거나
 * Hibernate SQL stdout 출력·DEBUG 로깅이 기본 활성 상태이면 e2-micro 컨테이너 TTFB 와
 * 디스크/CPU 부하가 악화된다. 로컬 개발에서는 환경변수로 켤 수 있도록 기본값을 운영 안전값으로 고정한다.
 */
class ProductionConfigDefaultsTest {

    @Test
    @DisplayName("application.yaml 기본 운영 설정은 Thymeleaf 캐시 ON, Hibernate show-sql/format_sql OFF, SQL/앱 기본 로그 레벨이 운영 안전값이다")
    void defaultProfileUsesProductionSafeCacheAndLogging() throws IOException {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        List<PropertySource<?>> sources = loader.load("application", new ClassPathResource("application.yaml"));
        assertThat(sources).isNotEmpty();

        // 첫 번째 YAML 문서 = 기본(운영) 프로파일
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(sources.get(0));

        assertThat(env.getProperty("spring.thymeleaf.cache", Boolean.class))
                .as("spring.thymeleaf.cache default")
                .isTrue();
        assertThat(env.getProperty("spring.jpa.show-sql", Boolean.class))
                .as("spring.jpa.show-sql default")
                .isFalse();
        assertThat(env.getProperty("spring.jpa.properties.hibernate.format_sql", Boolean.class))
                .as("hibernate.format_sql default")
                .isFalse();
        assertThat(env.getProperty("logging.level.me.singingsandhill.calendar"))
                .as("app default log level")
                .isEqualTo("INFO");
        assertThat(env.getProperty("logging.level.org.hibernate.SQL"))
                .as("hibernate SQL log level")
                .isEqualTo("WARN");
        assertThat(env.getProperty("logging.level.org.hibernate.orm.jdbc.bind"))
                .as("hibernate bind log level")
                .isEqualTo("WARN");
        assertThat(env.getProperty("adsense.client"))
                .as("adsense.client must remain empty pre-approval")
                .isNullOrEmpty();

        // G1 회귀 가드: ADSENSE_CLIENT 환경변수가 주어지면 코드 수정 없이 바인딩되어야 한다 (ADR common/seo/0019)
        StandardEnvironment withClient = new StandardEnvironment();
        withClient.getPropertySources().addFirst(sources.get(0));
        withClient.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource(
                "override", java.util.Map.of("ADSENSE_CLIENT", "ca-pub-7334667748813914")));
        assertThat(withClient.getProperty("adsense.client"))
                .as("adsense.client resolves ADSENSE_CLIENT placeholder")
                .isEqualTo("ca-pub-7334667748813914");
    }
}
