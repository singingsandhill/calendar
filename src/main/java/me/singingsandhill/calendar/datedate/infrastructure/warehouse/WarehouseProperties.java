package me.singingsandhill.calendar.datedate.infrastructure.warehouse;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * GA4 BigQuery 샌드박스 웨어하우스 설정 (ADR common/analytics/0001·0002).
 *
 * <p>기본 비활성 — {@code WAREHOUSE_ENABLED=true} 와 서비스 계정 키 파일
 * ({@code WAREHOUSE_CREDENTIALS_FILE}) 을 함께 줘야 켜진다. 키 파일은 읽기 시점(첫 토큰 요청)에
 * 로드되므로 경로가 틀려도 부팅은 실패하지 않고 작업만 WARN 로그로 건너뛴다.
 *
 * @param projectId       BigQuery 프로젝트 — {@code warehouse/mart-refresh.sql} 의 하드코딩 경로와 같아야 한다
 * @param location        데이터셋 위치 (GA4 export 데이터셋과 같은 리전)
 * @param dataset         스냅샷·마트 데이터셋 (기본 테이블 만료 59일 — 샌드박스 강제)
 * @param credentialsFile 서비스 계정 JSON 키 파일 경로
 */
@ConfigurationProperties(prefix = "warehouse")
public record WarehouseProperties(
        boolean enabled,
        String projectId,
        String location,
        String dataset,
        String credentialsFile
) {}
