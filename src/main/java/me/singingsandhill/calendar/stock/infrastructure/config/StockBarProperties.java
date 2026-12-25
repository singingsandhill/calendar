package me.singingsandhill.calendar.stock.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 분봉 수집 설정 {@code stock.bars.*} (ADR stock/observability/0005).
 */
@Component
@ConfigurationProperties(prefix = "stock.bars")
public class StockBarProperties {

    /** 15:40 장 마감 후 수집 on/off. 백필 관리자 API 는 이 값과 무관하게 동작한다. */
    private boolean enabled = true;

    /**
     * 지수 대용 ETF — KOSPI(KODEX 200), KOSDAQ(KODEX 코스닥150). 업종 분봉 API 는 과거 날짜를 받을 수 없어
     * 같은 종목 분봉 API 로 백필이 되는 ETF 를 쓴다.
     */
    private List<String> proxyCodes = new ArrayList<>(List.of("069500", "229200"));

    /** 보관 기간(일). KIS 는 최대 1년만 보관하므로 우리 쪽은 2년. 0 이하면 삭제하지 않는다. */
    private int retentionDays = 730;

    /** 수집기의 KIS 호출 최소 간격(ms). 100ms = 초당 10회, KIS 실전 한도(초당 20건)의 절반. */
    private long minCallIntervalMs = 100;

    /** PARTIAL·FAILED 재시도 한도. */
    private int maxAttempts = 3;

    /** 매일 수집 때 함께 메우는 직전 거래일 수 (서버가 멈췄던 날 따라잡기). */
    private int catchUpDays = 5;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public List<String> getProxyCodes() { return proxyCodes; }
    public void setProxyCodes(List<String> proxyCodes) {
        this.proxyCodes = proxyCodes != null ? proxyCodes : new ArrayList<>();
    }
    public int getRetentionDays() { return retentionDays; }
    public void setRetentionDays(int retentionDays) { this.retentionDays = retentionDays; }
    public long getMinCallIntervalMs() { return minCallIntervalMs; }
    public void setMinCallIntervalMs(long minCallIntervalMs) { this.minCallIntervalMs = minCallIntervalMs; }
    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
    public int getCatchUpDays() { return catchUpDays; }
    public void setCatchUpDays(int catchUpDays) { this.catchUpDays = catchUpDays; }
}
