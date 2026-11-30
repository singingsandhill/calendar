package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import jakarta.persistence.EntityManager;

/**
 * {@code warehouse.enabled=true} 일 때만 웨어하우스 빈을 만든다 — 꺼져 있으면 키 파일·외부 호출이 전혀 없다.
 */
@Configuration
@ConditionalOnProperty(name = "warehouse.enabled", havingValue = "true")
@EnableConfigurationProperties(WarehouseProperties.class)
public class WarehouseConfig {

    /**
     * 공용 스케줄러 풀(4 스레드, StockSchedulerConfig)을 오래 붙잡지 않도록 타임아웃을 짧게 둔다.
     * 적재·쿼리 작업은 제출만 하고 완료를 기다리지 않는다.
     */
    @Bean
    public RestClient warehouseRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(5).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(20).toMillis());
        return RestClient.builder().requestFactory(factory).build();
    }

    @Bean
    public GoogleAccessTokenProvider googleAccessTokenProvider(
            @Qualifier("warehouseRestClient") RestClient warehouseRestClient,
            WarehouseProperties properties,
            Clock clock) {
        String file = properties.credentialsFile();
        Path path = (file == null || file.isBlank()) ? null : Path.of(file);
        return new GoogleAccessTokenProvider(warehouseRestClient, path,
                GoogleAccessTokenProvider.DEFAULT_TOKEN_URI, clock);
    }

    @Bean
    public BigQueryRestClient bigQueryRestClient(
            @Qualifier("warehouseRestClient") RestClient warehouseRestClient,
            GoogleAccessTokenProvider googleAccessTokenProvider,
            WarehouseProperties properties) {
        return new BigQueryRestClient(warehouseRestClient, googleAccessTokenProvider,
                BigQueryRestClient.DEFAULT_API_ROOT, properties.projectId(), properties.location());
    }

    @Bean
    public ScheduleSnapshotReader scheduleSnapshotReader(EntityManager entityManager) {
        return new ScheduleSnapshotReader(entityManager);
    }

    @Bean
    public WarehouseExportService warehouseExportService(ScheduleSnapshotReader scheduleSnapshotReader,
                                                         BigQueryRestClient bigQueryRestClient,
                                                         WarehouseProperties properties,
                                                         Clock clock) {
        return new WarehouseExportService(scheduleSnapshotReader, bigQueryRestClient, properties, clock);
    }
}
