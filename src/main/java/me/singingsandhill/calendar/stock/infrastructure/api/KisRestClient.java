package me.singingsandhill.calendar.stock.infrastructure.api;

import me.singingsandhill.calendar.stock.application.observability.StockBotMetrics;
import me.singingsandhill.calendar.stock.domain.stock.StockProductType;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.*;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 한국투자증권 REST API 클라이언트
 */
@Component
public class KisRestClient {

    private static final Logger log = LoggerFactory.getLogger(KisRestClient.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");

    // 재시도 설정
    private static final int MAX_RETRY_ATTEMPTS = 3;
    private static final Duration INITIAL_BACKOFF = Duration.ofSeconds(1);
    private static final Duration MAX_BACKOFF = Duration.ofSeconds(4);
    private static final BigDecimal HUNDRED_MILLION = new BigDecimal("100000000");

    /**
     * KIS API 동시 호출 제한 (병렬화 시 rate-limit / 토큰 동시성 제약 보호).
     * KIS 가이드라인: 초당 20 TPS 권장. 보수적으로 8 동시.
     */
    private static final int MAX_CONCURRENT_CALLS = 8;
    private static final Duration ACQUIRE_TIMEOUT = Duration.ofSeconds(15);
    private final java.util.concurrent.Semaphore concurrencyGate =
        new java.util.concurrent.Semaphore(MAX_CONCURRENT_CALLS, true);

    private final WebClient webClient;
    private final KisAuthService authService;
    private final StockProperties stockProperties;
    private final ObjectProvider<StockBotMetrics> metricsProvider;

    public KisRestClient(WebClient.Builder webClientBuilder,
                         KisAuthService authService,
                         StockProperties stockProperties,
                         ObjectProvider<StockBotMetrics> metricsProvider) {
        this.authService = authService;
        this.stockProperties = stockProperties;
        this.metricsProvider = metricsProvider;
        this.webClient = webClientBuilder
            .baseUrl(stockProperties.getKis().getBaseUrl())
            .build();
    }

    private void recordCall() {
        StockBotMetrics m = metricsProvider.getIfAvailable();
        if (m != null) {
            m.recordApiCall();
        }
    }

    // ========== 재시도 로직 ==========

    /**
     * 재시도 가능한 예외인지 확인
     */
    private boolean isRetryableException(Throwable throwable) {
        if (throwable instanceof WebClientRequestException) {
            Throwable cause = throwable.getCause();
            return cause instanceof ConnectException
                || cause instanceof SocketTimeoutException
                || cause instanceof IOException
                || (cause != null && cause.getMessage() != null
                    && cause.getMessage().contains("prematurely closed"));
        }
        if (throwable instanceof WebClientResponseException e) {
            int status = e.getStatusCode().value();
            return status == 429 || status == 500 || status == 502 || status == 503 || status == 504;
        }
        return false;
    }

    /**
     * 지수 백오프 재시도 전략 생성
     */
    private Retry buildRetrySpec(String operation) {
        return Retry.backoff(MAX_RETRY_ATTEMPTS, INITIAL_BACKOFF)
            .maxBackoff(MAX_BACKOFF)
            .filter(this::isRetryableException)
            .doBeforeRetry(signal -> log.warn("Retry attempt {} for {}: {}",
                signal.totalRetries() + 1, operation, signal.failure().getMessage()));
    }

    /**
     * GET 요청 실행 (재시도 포함)
     */
    private <T> T executeGetWithRetry(String operation,
                                       java.util.function.Function<WebClient, Mono<T>> requestBuilder) {
        boolean acquired = false;
        try {
            acquired = concurrencyGate.tryAcquire(ACQUIRE_TIMEOUT.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
            if (!acquired) {
                log.warn("KIS concurrency gate timeout for {} after {}ms", operation, ACQUIRE_TIMEOUT.toMillis());
                return null;
            }
            recordCall();
            return requestBuilder.apply(webClient)
                .retryWhen(buildRetrySpec(operation))
                .timeout(TIMEOUT)
                .block();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Interrupted while waiting for KIS concurrency gate ({})", operation);
            return null;
        } catch (Exception e) {
            if (e.getCause() != null && isRetryableException(e.getCause())) {
                log.error("All {} retry attempts failed for {}: {}", MAX_RETRY_ATTEMPTS, operation, e.getMessage());
            } else {
                log.error("Error during {}: {}", operation, e.getMessage());
            }
            return null;
        } finally {
            if (acquired) {
                concurrencyGate.release();
            }
        }
    }

    /**
     * POST 요청 실행 (무재시도).
     *
     * 주문 POST 는 비멱등 — KIS 가 주문을 접수했는데 응답만 유실(타임아웃/5xx)된 경우
     * 재시도하면 동일 시장가 주문이 중복 전송된다. 실패는 즉시 null 반환하고 처리 여부는
     * 당일주문조회(TTTC0081R)로 확인하는 것이 안전하다.
     */
    private <T> T executePostNoRetry(String operation,
                                      java.util.function.Function<WebClient, Mono<T>> requestBuilder) {
        boolean acquired = false;
        try {
            acquired = concurrencyGate.tryAcquire(ACQUIRE_TIMEOUT.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
            if (!acquired) {
                log.warn("KIS concurrency gate timeout for {} after {}ms", operation, ACQUIRE_TIMEOUT.toMillis());
                return null;
            }
            recordCall();
            return requestBuilder.apply(webClient)
                .timeout(TIMEOUT)
                .block();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Interrupted while waiting for KIS concurrency gate ({})", operation);
            return null;
        } catch (Exception e) {
            log.error("Error during {} (no retry — 주문 접수 여부는 당일주문조회로 확인 필요): {}",
                operation, e.getMessage());
            return null;
        } finally {
            if (acquired) {
                concurrencyGate.release();
            }
        }
    }

    // ========== 시세 조회 APIs ==========

    /**
     * 주식현재가 시세 조회 (FHKST01010100) - 재시도 포함
     */
    public KisQuoteResponse getQuote(String stockCode) {
        log.debug("Fetching quote for {}", stockCode);

        if (!authService.isConfigured()) {
            log.warn("KIS API not configured, skipping quote fetch");
            return null;
        }

        Map<String, String> headers = authService.buildAuthHeaders("FHKST01010100");

        Map<String, Object> response = executeGetWithRetry("getQuote(" + stockCode + ")",
            client -> client.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/uapi/domestic-stock/v1/quotations/inquire-price")
                    .queryParam("FID_COND_MRKT_DIV_CODE", "J")
                    .queryParam("FID_INPUT_ISCD", stockCode)
                    .build())
                .headers(h -> headers.forEach(h::set))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response != null && "0".equals(response.get("rt_cd"))) {
            @SuppressWarnings("unchecked")
            Map<String, Object> output = (Map<String, Object>) response.get("output");
            return mapToQuoteResponse(output, stockCode);
        }
        return null;
    }

    private KisQuoteResponse mapToQuoteResponse(Map<String, Object> output, String stockCode) {
        return new KisQuoteResponse(
            stockCode,
            parseBigDecimal(output.get("stck_prpr")),
            parseBigDecimal(output.get("stck_oprc")),
            parseBigDecimal(output.get("stck_hgpr")),
            parseBigDecimal(output.get("stck_lwpr")),
            parseBigDecimal(output.get("stck_sdpr")),
            parseBigDecimal(output.get("prdy_vrss")),
            parseBigDecimal(output.get("prdy_ctrt")),
            parseLong(output.get("acml_vol")),
            parseBigDecimal(output.get("acml_tr_pbmn")),
            parseBigDecimal(output.get("hts_avls")).multiply(HUNDRED_MILLION),
            parseBigDecimal(output.get("vol_tnrt")),
            asString(output.get("iscd_stat_cls_code")),
            asString(output.get("temp_stop_yn")),
            asString(output.get("mrkt_warn_cls_code")),
            asString(output.get("sltr_yn"))
        );
    }

    /**
     * 체결강도 조회 (주식현재가 체결, FHKST01010300) - 재시도 포함.
     *
     * 시세(inquire-price) 응답에는 체결강도 필드가 없다 — 당일 체결강도({@code tday_rltv})는
     * 이 TR 의 최근 체결 행에서만 얻는다 (ADR stock/infrastructure/0007). 최신(첫) 행 값을
     * 반환하고, 실패/빈 응답/필드 부재는 null — 0 이 아니라 null 로 미집계를 구분해
     * 호출측(스크리닝 Floor 3·진입 검증)이 데이터 부족으로 처리하게 한다.
     */
    public BigDecimal getTradeStrength(String stockCode) {
        log.debug("Fetching trade strength for {}", stockCode);

        if (!authService.isConfigured()) {
            log.warn("KIS API not configured, skipping trade strength fetch");
            return null;
        }

        Map<String, String> headers = authService.buildAuthHeaders("FHKST01010300");

        Map<String, Object> response = executeGetWithRetry("getTradeStrength(" + stockCode + ")",
            client -> client.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/uapi/domestic-stock/v1/quotations/inquire-ccnl")
                    .queryParam("FID_COND_MRKT_DIV_CODE", "J")
                    .queryParam("FID_INPUT_ISCD", stockCode)
                    .build())
                .headers(h -> headers.forEach(h::set))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response == null || !"0".equals(response.get("rt_cd"))
                || !(response.get("output") instanceof List<?> rows) || rows.isEmpty()) {
            log.warn("[{}] 체결강도(inquire-ccnl) 미확보 — rt_cd={}, rows={}", stockCode,
                response != null ? response.get("rt_cd") : "null",
                response != null && response.get("output") instanceof List<?> r ? r.size() : "n/a");
            return null;
        }
        Object latest = rows.get(0);
        Object raw = latest instanceof Map<?, ?> m ? m.get("tday_rltv") : null;
        if (raw == null || raw.toString().isBlank()) {
            // 필드명 불일치/미집계 판별용 계측 — null 은 호출측에서 데이터 부족 처리.
            log.warn("[{}] 체결강도(tday_rltv) 부재 — firstRowKeys={}", stockCode,
                latest instanceof Map<?, ?> m ? m.keySet() : "n/a");
            return null;
        }
        try {
            return new BigDecimal(raw.toString().trim());
        } catch (NumberFormatException e) {
            log.warn("[{}] 체결강도(tday_rltv) 파싱 실패 — raw={}", stockCode, raw);
            return null;
        }
    }

    /**
     * 종목 기본정보 조회 (주식기본조회, CTPF1002R) - 재시도 포함. 실전투자 전용 TR.
     *
     * 스크리닝이 쓰는 시세(inquire-price)·체결(inquire-ccnl)·호가 TR 에는 종목명 필드가 없어
     * {@code Stock.stockName} 에 종목코드가 들어가던 문제의 데이터 소스
     * (ADR stock/infrastructure/0008). output 은 단일 객체 — 종목명은 {@code prdt_abrv_name}(약칭) 우선,
     * 없으면 {@code prdt_name}. 같은 응답의 {@code scty_grp_id_cd}(증권그룹ID코드)로 상품 유형을 정한다
     * (ADR stock/algorithm/0011 — 추가 호출 없음). 실패/rt_cd≠0 는 null, 필드 부재는 해당 값만 null —
     * 호출측이 종목코드로 대체한다(종전 동작). 스펙 미검증 필드 매핑 사고 전력(ADR 0007)이 있어 필드 부재 시
     * output 키 목록을 WARN 으로 남긴다.
     */
    public KisStockInfo getStockInfo(String stockCode) {
        log.debug("Fetching stock info for {}", stockCode);

        if (!authService.isConfigured()) {
            log.warn("KIS API not configured, skipping stock name fetch");
            return null;
        }

        Map<String, String> headers = authService.buildAuthHeaders("CTPF1002R");

        Map<String, Object> response = executeGetWithRetry("getStockInfo(" + stockCode + ")",
            client -> client.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/uapi/domestic-stock/v1/quotations/search-stock-info")
                    .queryParam("PDNO", stockCode)
                    .queryParam("PRDT_TYPE_CD", "300")   // 300 = 주식/ETF/ETN/ELW
                    .build())
                .headers(h -> headers.forEach(h::set))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response == null || !"0".equals(response.get("rt_cd"))
                || !(response.get("output") instanceof Map<?, ?> output)) {
            log.warn("[{}] 종목명(search-stock-info) 미확보 — rt_cd={}, msg1={}", stockCode,
                response != null ? response.get("rt_cd") : "null",
                response != null ? response.get("msg1") : "n/a");
            return null;
        }
        String name = asString(output.get("prdt_abrv_name"));
        if (name == null || name.isBlank()) {
            name = asString(output.get("prdt_name"));
        }
        if (name == null || name.isBlank()) {
            // 필드명 불일치 판별용 계측 (getTradeStrength 의 firstRowKeys 와 같은 목적).
            log.warn("[{}] 종목명(prdt_abrv_name/prdt_name) 부재 — outputKeys={}", stockCode, output.keySet());
            name = null;
        }
        String groupCode = asString(output.get("scty_grp_id_cd"));
        StockProductType productType = StockProductType.fromSecurityGroupCode(groupCode);
        if (groupCode == null || groupCode.isBlank()) {
            log.warn("[{}] 상품 유형(scty_grp_id_cd) 부재 — outputKeys={}", stockCode, output.keySet());
        } else if (productType == null) {
            log.debug("[{}] 미매핑 증권그룹 {} — 상품 유형 모름", stockCode, groupCode);
        }
        return new KisStockInfo(name, productType);
    }

    private String asString(Object value) {
        return value != null ? value.toString().trim() : null;
    }

    /**
     * 호가 조회 (FHKST01010200) - 재시도 포함
     */
    public KisOrderbookResponse getOrderbook(String stockCode) {
        log.debug("Fetching orderbook for {}", stockCode);

        if (!authService.isConfigured()) {
            return null;
        }

        Map<String, String> headers = authService.buildAuthHeaders("FHKST01010200");

        Map<String, Object> response = executeGetWithRetry("getOrderbook(" + stockCode + ")",
            client -> client.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/uapi/domestic-stock/v1/quotations/inquire-asking-price-exp-ccn")
                    .queryParam("FID_COND_MRKT_DIV_CODE", "J")
                    .queryParam("FID_INPUT_ISCD", stockCode)
                    .build())
                .headers(h -> headers.forEach(h::set))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response != null && "0".equals(response.get("rt_cd"))) {
            @SuppressWarnings("unchecked")
            Map<String, Object> output = (Map<String, Object>) response.get("output1");
            return mapToOrderbookResponse(output, stockCode);
        }
        return null;
    }

    private KisOrderbookResponse mapToOrderbookResponse(Map<String, Object> output, String stockCode) {
        return new KisOrderbookResponse(
            stockCode,
            parseBigDecimal(output.get("askp1")),
            parseBigDecimal(output.get("askp2")),
            parseBigDecimal(output.get("askp3")),
            parseBigDecimal(output.get("bidp1")),
            parseBigDecimal(output.get("bidp2")),
            parseBigDecimal(output.get("bidp3")),
            parseLong(output.get("askp_rsqn1")),
            parseLong(output.get("askp_rsqn2")),
            parseLong(output.get("askp_rsqn3")),
            parseLong(output.get("bidp_rsqn1")),
            parseLong(output.get("bidp_rsqn2")),
            parseLong(output.get("bidp_rsqn3")),
            parseLong(output.get("total_askp_rsqn")),
            parseLong(output.get("total_bidp_rsqn"))
        );
    }

    /**
     * 일자별 시세 조회 (FHKST01010400) - 재시도 포함
     */
    public List<KisDailyPriceResponse> getDailyPrices(String stockCode, int days) {
        log.debug("Fetching {} days of daily prices for {}", days, stockCode);

        if (!authService.isConfigured()) {
            return Collections.emptyList();
        }

        Map<String, String> headers = authService.buildAuthHeaders("FHKST01010400");

        Map<String, Object> response = executeGetWithRetry("getDailyPrices(" + stockCode + ")",
            client -> client.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/uapi/domestic-stock/v1/quotations/inquire-daily-price")
                    .queryParam("FID_COND_MRKT_DIV_CODE", "J")
                    .queryParam("FID_INPUT_ISCD", stockCode)
                    .queryParam("FID_PERIOD_DIV_CODE", "D")
                    .queryParam("FID_ORG_ADJ_PRC", "0")
                    .build())
                .headers(h -> headers.forEach(h::set))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response != null && "0".equals(response.get("rt_cd"))) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> outputs = (List<Map<String, Object>>) response.get("output");
            if (outputs != null) {
                return outputs.stream()
                    .limit(days)
                    .map(this::mapToDailyPriceResponse)
                    .toList();
            }
        }
        return Collections.emptyList();
    }

    private KisDailyPriceResponse mapToDailyPriceResponse(Map<String, Object> output) {
        return new KisDailyPriceResponse(
            (String) output.get("stck_bsop_date"),
            parseBigDecimal(output.get("stck_oprc")),
            parseBigDecimal(output.get("stck_hgpr")),
            parseBigDecimal(output.get("stck_lwpr")),
            parseBigDecimal(output.get("stck_clpr")),
            parseLong(output.get("acml_vol")),
            parseBigDecimal(output.get("acml_tr_pbmn")),
            parseBigDecimal(output.get("prdy_vrss")),
            (String) output.get("prdy_vrss_sign"),
            parseBigDecimal(output.get("prdy_ctrt"))
        );
    }

    /**
     * 주식일별분봉조회 (FHKST03010230) — 과거 날짜의 1분봉, 호출당 최대 120건, KIS 보관 최대 1년
     * (ADR stock/observability/0005). {@code hhmmss} 시각부터 거꾸로 120분을 준다.
     *
     * 과거 데이터 포함 여부는 N — 요청한 날짜만 받는다(전일 분봉 혼입 방지). 실패(rt_cd≠0·네트워크)는 null,
     * 성공했는데 행이 없으면 빈 리스트 — 호출측이 FAILED 와 NO_DATA 를 구분한다.
     */
    public List<KisMinuteBar> getMinuteBarsOfDay(String stockCode, LocalDate date, String hhmmss) {
        if (!authService.isConfigured()) {
            return null;
        }
        String yyyymmdd = date.format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        Map<String, String> headers = authService.buildAuthHeaders("FHKST03010230");

        Map<String, Object> response = executeGetWithRetry("getMinuteBarsOfDay(" + stockCode + "," + yyyymmdd + "," + hhmmss + ")",
            client -> client.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/uapi/domestic-stock/v1/quotations/inquire-time-dailychartprice")
                    .queryParam("FID_COND_MRKT_DIV_CODE", "J")
                    .queryParam("FID_INPUT_ISCD", stockCode)
                    .queryParam("FID_INPUT_HOUR_1", hhmmss)
                    .queryParam("FID_INPUT_DATE_1", yyyymmdd)
                    .queryParam("FID_PW_DATA_INCU_YN", "N")
                    .queryParam("FID_FAKE_TICK_INCU_YN", "")
                    .build())
                .headers(h -> headers.forEach(h::set))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response == null || !"0".equals(response.get("rt_cd"))) {
            log.warn("[{}] 일별분봉 조회 실패 date={} hour={} rt_cd={} msg={}", stockCode, yyyymmdd, hhmmss,
                response != null ? response.get("rt_cd") : "null", response != null ? response.get("msg1") : "");
            return null;
        }
        if (!(response.get("output2") instanceof List<?> rows)) {
            return Collections.emptyList();
        }
        List<KisMinuteBar> bars = new java.util.ArrayList<>(rows.size());
        for (Object row : rows) {
            if (!(row instanceof Map<?, ?> m)) {
                continue;
            }
            String d = asString(m.get("stck_bsop_date"));
            String t = asString(m.get("stck_cntg_hour"));
            if (d == null || t == null || d.isBlank() || t.isBlank()) {
                continue;
            }
            bars.add(new KisMinuteBar(d.trim(), t.trim(),
                parseInteger(m.get("stck_oprc")),
                parseInteger(m.get("stck_hgpr")),
                parseInteger(m.get("stck_lwpr")),
                parseInteger(m.get("stck_prpr")),
                parseLong(m.get("cntg_vol"))));
        }
        return bars;
    }

    /**
     * 국내주식기간별시세 일봉 (FHKST03010100) — 기간 지정, 호출당 최대 100건 (ADR stock/observability/0005).
     *
     * 백필·유니버스 기록의 시가 갭 계산용: 종목당 한 번으로 여러 날짜의 시가/전일 종가를 얻는다.
     * {@link #getDailyPrices} (FHKST01010400) 는 최근 30일만 준다. 결과는 날짜 오름차순. 실패는 null.
     */
    public List<KisDailyPriceResponse> getDailyChart(String stockCode, LocalDate from, LocalDate to) {
        if (!authService.isConfigured()) {
            return null;
        }
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.BASIC_ISO_DATE;
        Map<String, String> headers = authService.buildAuthHeaders("FHKST03010100");

        Map<String, Object> response = executeGetWithRetry("getDailyChart(" + stockCode + ")",
            client -> client.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/uapi/domestic-stock/v1/quotations/inquire-daily-itemchartprice")
                    .queryParam("FID_COND_MRKT_DIV_CODE", "J")
                    .queryParam("FID_INPUT_ISCD", stockCode)
                    .queryParam("FID_INPUT_DATE_1", from.format(f))
                    .queryParam("FID_INPUT_DATE_2", to.format(f))
                    .queryParam("FID_PERIOD_DIV_CODE", "D")
                    .queryParam("FID_ORG_ADJ_PRC", "0")
                    .build())
                .headers(h -> headers.forEach(h::set))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response == null || !"0".equals(response.get("rt_cd"))) {
            log.warn("[{}] 기간별 일봉 조회 실패 rt_cd={} msg={}", stockCode,
                response != null ? response.get("rt_cd") : "null", response != null ? response.get("msg1") : "");
            return null;
        }
        if (!(response.get("output2") instanceof List<?> rows)) {
            return Collections.emptyList();
        }
        List<KisDailyPriceResponse> days = new java.util.ArrayList<>(rows.size());
        for (Object row : rows) {
            if (row instanceof Map<?, ?> m) {
                @SuppressWarnings("unchecked")
                Map<String, Object> mm = (Map<String, Object>) m;
                String d = asString(mm.get("stck_bsop_date"));
                if (d != null && !d.isBlank()) {
                    days.add(mapToDailyPriceResponse(mm));
                }
            }
        }
        days.sort(java.util.Comparator.comparing(KisDailyPriceResponse::tradingDate));
        return days;
    }

    /**
     * 거래량 순위 상위 종목코드 조회 (국내주식 순위분석 &gt; 거래량순위, FHPST01710000).
     *
     * Gap &amp; Pullback 유니버스의 동적 소스. 거래일 1회(스크리닝 09:20) 호출되어 스냅샷 캐시되며,
     * 어떤 사유로든 실패하면 빈 리스트를 반환해 호출측이 정적 fallback-codes 로 폴백한다(무회귀).
     *
     * @param count 상위 N 종목코드 (응답 순위 상위부터)
     * @return 단축 종목코드 리스트 (실패 시 빈 리스트)
     */
    public List<String> getTopVolumeCodes(int count) {
        if (count <= 0 || !authService.isConfigured()) {
            return Collections.emptyList();
        }
        log.debug("Fetching top {} volume-ranked codes", count);

        Map<String, String> headers = authService.buildAuthHeaders("FHPST01710000");

        Map<String, Object> response = executeGetWithRetry("getTopVolumeCodes",
            client -> client.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/uapi/domestic-stock/v1/quotations/volume-rank")
                    .queryParam("FID_COND_MRKT_DIV_CODE", "J")    // KRX
                    .queryParam("FID_COND_SCR_DIV_CODE", "20171")  // 거래량순위 화면
                    .queryParam("FID_INPUT_ISCD", "0000")          // 전체
                    .queryParam("FID_DIV_CLS_CODE", "0")           // 전체(보통주+우선주)
                    .queryParam("FID_BLNG_CLS_CODE", "0")          // 평균거래량 기준
                    .queryParam("FID_TRGT_CLS_CODE", "111111111")  // 증거금 전체
                    .queryParam("FID_TRGT_EXLS_CLS_CODE", "0000000000") // 제외 없음
                    .queryParam("FID_INPUT_PRICE_1", "0")          // 가격 하한
                    .queryParam("FID_INPUT_PRICE_2", "1000000")    // 가격 상한
                    .queryParam("FID_VOL_CNT", "100000")           // 최소 거래량
                    .queryParam("FID_INPUT_DATE_1", "")
                    .build())
                .headers(h -> headers.forEach(h::set))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response == null || !"0".equals(response.get("rt_cd"))) {
            log.warn("Volume-rank API returned no data (rt_cd={})",
                response != null ? response.get("rt_cd") : "null");
            return Collections.emptyList();
        }
        if (!(response.get("output") instanceof List<?> rows)) {
            return Collections.emptyList();
        }

        List<String> codes = new ArrayList<>();
        for (Object row : rows) {
            if (codes.size() >= count) {
                break;
            }
            if (row instanceof Map<?, ?> m) {
                // 거래량순위 응답의 단축코드 필드는 mksc_shrn_iscd; 일부 TR 호환 위해 폴백.
                Object code = m.get("mksc_shrn_iscd");
                if (code == null) {
                    code = m.get("stck_shrn_iscd");
                }
                if (code != null) {
                    String c = code.toString().trim();
                    if (!c.isEmpty()) {
                        codes.add(c);
                    }
                }
            }
        }
        if (codes.isEmpty()) {
            // rt_cd=0 인데 0건: 응답 rows 자체가 비는지(장 시작 전 정상) / 코드 필드명 불일치인지 판별용 계측.
            Object first = rows.isEmpty() ? null : rows.get(0);
            log.warn("Volume-rank success but 0 codes — rows={}, firstRowKeys={}",
                rows.size(), first instanceof Map<?, ?> m ? m.keySet() : "n/a");
        }
        if (codes.size() < count) {
            // 축소 응답은 정상이 아니다 — 호출측(UniverseBuilder)이 정적 폴백으로 보강하지만,
            // 원인(장 전 호출/파라미터 오류/스펙 변경)은 여기서만 판별 가능하다.
            log.warn("Volume-rank returned {} codes (requested {})", codes.size(), count);
        } else {
            log.debug("Volume-rank returned {} codes", codes.size());
        }
        return codes;
    }

    // ========== 계좌 조회 APIs ==========

    /**
     * 주식잔고조회 (TTTC8434R) - 재시도 포함
     */
    public KisBalanceResponse getBalance() {
        log.debug("Fetching account balance");

        if (!authService.isConfigured()) {
            return null;
        }

        String trId = stockProperties.getKis().isProduction() ? "TTTC8434R" : "VTTC8434R";
        Map<String, String> headers = authService.buildAuthHeaders(trId);

        Map<String, Object> response = executeGetWithRetry("getBalance",
            client -> client.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/uapi/domestic-stock/v1/trading/inquire-balance")
                    .queryParam("CANO", authService.getAccountNumber())
                    .queryParam("ACNT_PRDT_CD", authService.getAccountProductCode())
                    .queryParam("AFHR_FLPR_YN", "N")
                    .queryParam("INQR_DVSN", "02")
                    .queryParam("UNPR_DVSN", "01")
                    .queryParam("FUND_STTL_ICLD_YN", "N")
                    .queryParam("FNCG_AMT_AUTO_RDPT_YN", "N")
                    .queryParam("PRCS_DVSN", "00")
                    .queryParam("CTX_AREA_FK100", "")
                    .queryParam("CTX_AREA_NK100", "")
                    .build())
                .headers(h -> headers.forEach(h::set))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response != null && "0".equals(response.get("rt_cd"))) {
            return mapToBalanceResponse(response);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private KisBalanceResponse mapToBalanceResponse(Map<String, Object> response) {
        List<Map<String, Object>> output1 = (List<Map<String, Object>>) response.get("output1");
        List<Map<String, Object>> output2 = (List<Map<String, Object>>) response.get("output2");

        List<KisBalanceResponse.HoldingStock> holdings = output1 != null
            ? output1.stream().map(this::mapToHoldingStock).toList()
            : Collections.emptyList();

        List<KisBalanceResponse.AccountSummary> summaries = output2 != null
            ? output2.stream().map(this::mapToAccountSummary).toList()
            : Collections.emptyList();

        return new KisBalanceResponse(holdings, summaries);
    }

    private KisBalanceResponse.HoldingStock mapToHoldingStock(Map<String, Object> output) {
        return new KisBalanceResponse.HoldingStock(
            (String) output.get("pdno"),
            (String) output.get("prdt_name"),
            parseInteger(output.get("hldg_qty")),
            parseBigDecimal(output.get("pchs_avg_pric")),
            parseBigDecimal(output.get("prpr")),
            parseBigDecimal(output.get("evlu_amt")),
            parseBigDecimal(output.get("evlu_pfls_amt")),
            parseBigDecimal(output.get("evlu_pfls_rt")),
            parseBigDecimal(output.get("pchs_amt"))
        );
    }

    private KisBalanceResponse.AccountSummary mapToAccountSummary(Map<String, Object> output) {
        return new KisBalanceResponse.AccountSummary(
            parseBigDecimal(output.get("dnca_tot_amt")),
            parseBigDecimal(output.get("nxdy_excc_amt")),
            parseBigDecimal(output.get("prvs_rcdl_excc_amt")),
            parseBigDecimal(output.get("tot_evlu_amt")),
            parseBigDecimal(output.get("evlu_pfls_smtl_amt"))
        );
    }

    /**
     * 매수가능조회 (TTTC8908R) - 재시도 포함
     */
    public KisBuyingPowerResponse getBuyingPower(String stockCode, BigDecimal price) {
        log.debug("Fetching buying power for {} at price {}", stockCode, price);

        if (!authService.isConfigured()) {
            return null;
        }

        String trId = stockProperties.getKis().isProduction() ? "TTTC8908R" : "VTTC8908R";
        Map<String, String> headers = authService.buildAuthHeaders(trId);

        Map<String, Object> response = executeGetWithRetry("getBuyingPower(" + stockCode + ")",
            client -> client.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/uapi/domestic-stock/v1/trading/inquire-psbl-order")
                    .queryParam("CANO", authService.getAccountNumber())
                    .queryParam("ACNT_PRDT_CD", authService.getAccountProductCode())
                    .queryParam("PDNO", stockCode)
                    .queryParam("ORD_UNPR", price.toPlainString())
                    .queryParam("ORD_DVSN", "01")
                    .queryParam("CMA_EVLU_AMT_ICLD_YN", "N")
                    .queryParam("OVRS_ICLD_YN", "N")
                    .build())
                .headers(h -> headers.forEach(h::set))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response != null && "0".equals(response.get("rt_cd"))) {
            @SuppressWarnings("unchecked")
            Map<String, Object> output = (Map<String, Object>) response.get("output");
            return mapToBuyingPowerResponse(output);
        }
        return null;
    }

    private KisBuyingPowerResponse mapToBuyingPowerResponse(Map<String, Object> output) {
        KisBuyingPowerResponse.BuyingPower power = new KisBuyingPowerResponse.BuyingPower(
            parseBigDecimal(output.get("ord_psbl_cash")),
            parseBigDecimal(output.get("ord_psbl_sbst")),
            parseBigDecimal(output.get("ruse_psbl_amt")),
            parseBigDecimal(output.get("max_buy_amt")),
            parseInteger(output.get("max_buy_qty")),
            parseBigDecimal(output.get("nrcvb_buy_amt")),
            parseInteger(output.get("nrcvb_buy_qty"))
        );
        return new KisBuyingPowerResponse(power);
    }

    // ========== 주문 APIs ==========

    /**
     * 매수주문 (TTTC0012U)
     */
    public KisOrderResponse placeBuyOrder(String stockCode, int quantity, BigDecimal price, boolean isMarketOrder) {
        log.info("Placing buy order: {} x {} @ {}", stockCode, quantity, isMarketOrder ? "market" : price);

        String trId = stockProperties.getKis().isProduction() ? "TTTC0012U" : "VTTC0012U";
        String orderType = isMarketOrder ? "01" : "00";

        return executeOrder(trId, stockCode, quantity, price, orderType);
    }

    /**
     * 매도주문 (TTTC0011U)
     */
    public KisOrderResponse placeSellOrder(String stockCode, int quantity, BigDecimal price, boolean isMarketOrder) {
        log.info("Placing sell order: {} x {} @ {}", stockCode, quantity, isMarketOrder ? "market" : price);

        String trId = stockProperties.getKis().isProduction() ? "TTTC0011U" : "VTTC0011U";
        String orderType = isMarketOrder ? "01" : "00";

        return executeOrder(trId, stockCode, quantity, price, orderType);
    }

    private KisOrderResponse executeOrder(String trId, String stockCode, int quantity, BigDecimal price, String orderType) {
        if (!authService.isConfigured()) {
            log.warn("KIS API not configured, skipping order");
            return null;
        }

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("CANO", authService.getAccountNumber());
        requestBody.put("ACNT_PRDT_CD", authService.getAccountProductCode());
        requestBody.put("PDNO", stockCode);
        requestBody.put("ORD_DVSN", orderType);
        requestBody.put("ORD_QTY", String.valueOf(quantity));
        requestBody.put("ORD_UNPR", price != null ? price.toPlainString() : "0");
        requestBody.put("EXCG_ID_DVSN_CD", "KRX"); // 시세가 KRX 전용(J)이므로 주문 라우팅도 KRX 고정 (미입력 기본값 의존 회피)

        String hashkey = authService.generateHashkey(requestBody);
        Map<String, String> headers = authService.buildAuthHeaders(trId);

        Map<String, Object> response = executePostNoRetry("executeOrder(" + stockCode + ")",
            client -> client.post()
                .uri("/uapi/domestic-stock/v1/trading/order-cash")
                .headers(h -> {
                    headers.forEach(h::set);
                    if (hashkey != null) {
                        h.set("hashkey", hashkey);
                    }
                })
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(requestBody)
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response != null) {
            String resultCode = (String) response.get("rt_cd");
            String msgCode = (String) response.get("msg_cd");
            String msg = (String) response.get("msg1");

            @SuppressWarnings("unchecked")
            Map<String, Object> output = (Map<String, Object>) response.get("output");
            KisOrderResponse.OrderOutput orderOutput = null;
            if (output != null) {
                orderOutput = new KisOrderResponse.OrderOutput(
                    (String) output.get("ODNO"),
                    (String) output.get("ORD_TMD")
                );
            }

            KisOrderResponse orderResponse = new KisOrderResponse(resultCode, msgCode, msg, orderOutput);

            if (orderResponse.isSuccess()) {
                log.info("Order placed successfully: {}", orderResponse.getOrderId());
            } else {
                log.error("Order failed: [{}] {}", msgCode, msg);
            }

            return orderResponse;
        }
        return null;
    }

    /**
     * 일별주문체결조회 (TTTC0081R) - 재시도 포함
     */
    public KisOrderDetailResponse getOrderHistory(LocalDate date) {
        log.debug("Fetching order history for {}", date);

        if (!authService.isConfigured()) {
            return null;
        }

        String trId = stockProperties.getKis().isProduction() ? "TTTC0081R" : "VTTC0081R";
        Map<String, String> headers = authService.buildAuthHeaders(trId);
        String dateStr = date.format(DATE_FORMATTER);

        Map<String, Object> response = executeGetWithRetry("getOrderHistory(" + date + ")",
            client -> client.get()
                .uri(uriBuilder -> uriBuilder
                    .path("/uapi/domestic-stock/v1/trading/inquire-daily-ccld")
                    .queryParam("CANO", authService.getAccountNumber())
                    .queryParam("ACNT_PRDT_CD", authService.getAccountProductCode())
                    .queryParam("INQR_STRT_DT", dateStr)
                    .queryParam("INQR_END_DT", dateStr)
                    .queryParam("SLL_BUY_DVSN_CD", "00")
                    .queryParam("INQR_DVSN", "00")
                    .queryParam("PDNO", "")
                    .queryParam("CCLD_DVSN", "00")
                    .queryParam("ORD_GNO_BRNO", "")
                    .queryParam("ODNO", "")
                    .queryParam("INQR_DVSN_3", "00")
                    .queryParam("INQR_DVSN_1", "")
                    .queryParam("CTX_AREA_FK100", "")
                    .queryParam("CTX_AREA_NK100", "")
                    .build())
                .headers(h -> headers.forEach(h::set))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {}));

        if (response != null && "0".equals(response.get("rt_cd"))) {
            return mapToOrderDetailResponse(response);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private KisOrderDetailResponse mapToOrderDetailResponse(Map<String, Object> response) {
        List<Map<String, Object>> output1 = (List<Map<String, Object>>) response.get("output1");

        List<KisOrderDetailResponse.OrderDetail> orders = output1 != null
            ? output1.stream().map(this::mapToOrderDetail).toList()
            : Collections.emptyList();

        return new KisOrderDetailResponse(
            (String) response.get("rt_cd"),
            (String) response.get("msg_cd"),
            (String) response.get("msg1"),
            orders
        );
    }

    private KisOrderDetailResponse.OrderDetail mapToOrderDetail(Map<String, Object> output) {
        return new KisOrderDetailResponse.OrderDetail(
            (String) output.get("odno"),
            (String) output.get("pdno"),
            (String) output.get("prdt_name"),
            (String) output.get("sll_buy_dvsn_cd"),
            parseInteger(output.get("ord_qty")),
            parseBigDecimal(output.get("ord_unpr")),
            parseInteger(output.get("tot_ccld_qty")),
            parseBigDecimal(output.get("avg_prvs")),
            (String) output.get("ord_tmd"),
            (String) output.get("ord_gno_brno"),
            (String) output.get("orgn_odno"),
            (String) output.get("ord_dvsn_name"),
            (String) output.get("ccld_cndt_name")
        );
    }

    // ========== Utility Methods ==========

    private void logApiError(String operation, WebClientResponseException e) {
        if (e.getStatusCode() == HttpStatus.UNAUTHORIZED) {
            log.error("Authentication failed while {}: {} - Check API keys", operation, e.getResponseBodyAsString());
        } else if (e.getStatusCode() == HttpStatus.TOO_MANY_REQUESTS) {
            log.warn("Rate limited while {}: {}", operation, e.getResponseBodyAsString());
        } else {
            log.error("API error while {}: {} - {}", operation, e.getStatusCode(), e.getResponseBodyAsString());
        }
    }

    private BigDecimal parseBigDecimal(Object value) {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof Number) return BigDecimal.valueOf(((Number) value).doubleValue());
        String str = value.toString().trim();
        if (str.isEmpty()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(str);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    private Long parseLong(Object value) {
        if (value == null) return 0L;
        if (value instanceof Number) return ((Number) value).longValue();
        String str = value.toString().trim();
        if (str.isEmpty()) return 0L;
        try {
            return Long.parseLong(str);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private Integer parseInteger(Object value) {
        if (value == null) return 0;
        if (value instanceof Number) return ((Number) value).intValue();
        String str = value.toString().trim();
        if (str.isEmpty()) return 0;
        try {
            return Integer.parseInt(str);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
