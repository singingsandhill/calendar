package me.singingsandhill.calendar.stock.infrastructure.api;

import me.singingsandhill.calendar.stock.domain.trade.StockTrade;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.*;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 한국투자증권 API 통합 클라이언트
 * - 인증, 시세조회, 계좌조회, 주문 기능을 통합 제공
 */
@Component
public class KoreaInvestmentApiClient {

    private static final Logger log = LoggerFactory.getLogger(KoreaInvestmentApiClient.class);

    private final KisAuthService authService;
    private final KisRestClient restClient;
    private final StockProperties stockProperties;

    public KoreaInvestmentApiClient(KisAuthService authService,
                                     KisRestClient restClient,
                                     StockProperties stockProperties) {
        this.authService = authService;
        this.restClient = restClient;
        this.stockProperties = stockProperties;
    }

    // ========== Authentication ==========

    /**
     * API 설정 여부 확인
     */
    public boolean isConfigured() {
        return authService.isConfigured();
    }

    /**
     * 인증 여부 확인
     */
    public boolean isAuthenticated() {
        return authService.getAccessToken() != null;
    }

    /**
     * 토큰 폐기 (종료 시 호출)
     */
    public void revokeToken() {
        authService.revokeToken();
    }

    // ========== Market Data ==========

    /**
     * 주식현재가 시세 조회
     */
    public KisQuoteResponse getQuote(String stockCode) {
        return restClient.getQuote(stockCode);
    }

    /**
     * 호가 조회
     */
    public KisOrderbookResponse getOrderbook(String stockCode) {
        return restClient.getOrderbook(stockCode);
    }

    /**
     * 일자별 시세 조회
     */
    public List<KisDailyPriceResponse> getDailyPrices(String stockCode, int days) {
        return restClient.getDailyPrices(stockCode, days);
    }

    /**
     * 과거 날짜의 1분봉 (FHKST03010230) — hhmmss 부터 거꾸로 최대 120분. 실패 null, 빈 응답 빈 리스트.
     */
    public List<KisMinuteBar> getMinuteBarsOfDay(String stockCode, LocalDate date, String hhmmss) {
        return restClient.getMinuteBarsOfDay(stockCode, date, hhmmss);
    }

    /**
     * 기간 일봉 (FHKST03010100, 최대 100건, 날짜 오름차순). 실패 null.
     */
    public List<KisDailyPriceResponse> getDailyChart(String stockCode, LocalDate from, LocalDate to) {
        return restClient.getDailyChart(stockCode, from, to);
    }

    /**
     * 거래량 순위 상위 종목코드 (유니버스 동적 소스). 실패 시 빈 리스트.
     */
    public List<String> getTopVolumeCodes(int count) {
        return restClient.getTopVolumeCodes(count);
    }

    /**
     * 전일 종가 조회
     */
    public BigDecimal getPreviousClose(String stockCode) {
        List<KisDailyPriceResponse> prices = getDailyPrices(stockCode, 1);
        if (prices.isEmpty()) {
            return null;
        }
        return prices.get(0).closePrice();
    }

    /**
     * 갭 비율 계산
     */
    public BigDecimal calculateGapPercent(String stockCode) {
        KisQuoteResponse quote = getQuote(stockCode);
        if (quote != null) {
            return quote.calculateGapPercent();
        }
        return null;
    }

    /**
     * 체결강도 조회 — 주식현재가 체결(FHKST01010300, inquire-ccnl)의 tday_rltv.
     * 시세 TR 에는 체결강도 필드가 없다 (ADR stock/infrastructure/0007).
     * 실패/미집계 시 null.
     */
    public BigDecimal getTradeStrength(String stockCode) {
        return restClient.getTradeStrength(stockCode);
    }

    /**
     * 종목 기본정보 — 주식기본조회(CTPF1002R, search-stock-info)의 종목명(prdt_abrv_name, 없으면 prdt_name)과
     * 상품 유형(scty_grp_id_cd). 스크리닝 TR 3종에는 종목명 필드가 없다 (ADR stock/infrastructure/0008·algorithm/0011).
     * 조회 실패 시 null.
     */
    public KisStockInfo getStockInfo(String stockCode) {
        return restClient.getStockInfo(stockCode);
    }

    /**
     * 스프레드 비율 조회
     */
    public BigDecimal getSpreadPercent(String stockCode) {
        KisOrderbookResponse orderbook = getOrderbook(stockCode);
        if (orderbook != null) {
            return orderbook.calculateSpreadPercent();
        }
        return null;
    }

    // ========== Account ==========

    /**
     * 계좌 잔고 조회
     */
    public KisBalanceResponse getBalance() {
        return restClient.getBalance();
    }

    /**
     * 예수금 조회
     */
    public BigDecimal getAvailableCash() {
        KisBalanceResponse balance = getBalance();
        if (balance != null && balance.summary() != null && !balance.summary().isEmpty()) {
            return balance.summary().get(0).availableDeposit();
        }
        return BigDecimal.ZERO;
    }

    /**
     * 매수 가능 수량 조회
     */
    public int getBuyableQuantity(String stockCode, BigDecimal price) {
        KisBuyingPowerResponse response = restClient.getBuyingPower(stockCode, price);
        if (response != null) {
            return response.getMaxBuyQuantity();
        }
        return 0;
    }

    /**
     * 보유 종목 조회
     */
    public List<KisBalanceResponse.HoldingStock> getHoldings() {
        KisBalanceResponse balance = getBalance();
        if (balance != null && balance.holdings() != null) {
            return balance.holdings();
        }
        return List.of();
    }

    /**
     * 특정 종목 보유 수량 조회
     */
    public int getHoldingQuantity(String stockCode) {
        return getHoldings().stream()
            .filter(h -> stockCode.equals(h.stockCode()))
            .map(KisBalanceResponse.HoldingStock::quantity)
            .findFirst()
            .orElse(0);
    }

    // ========== Orders ==========

    /**
     * 시장가 매수
     */
    public KisOrderResponse buyMarket(String stockCode, int quantity) {
        if (!isLiveMode()) {
            return simulateOrder(stockCode, quantity, BigDecimal.ZERO, "BUY_MARKET");
        }
        log.info("Executing market buy: {} x {}", stockCode, quantity);
        return restClient.placeBuyOrder(stockCode, quantity, BigDecimal.ZERO, true);
    }

    /**
     * 지정가 매수
     */
    public KisOrderResponse buyLimit(String stockCode, int quantity, BigDecimal price) {
        if (!isLiveMode()) {
            return simulateOrder(stockCode, quantity, price, "BUY_LIMIT");
        }
        log.info("Executing limit buy: {} x {} @ {}", stockCode, quantity, price);
        return restClient.placeBuyOrder(stockCode, quantity, price, false);
    }

    /**
     * 시장가 매도
     */
    public KisOrderResponse sellMarket(String stockCode, int quantity) {
        if (!isLiveMode()) {
            return simulateOrder(stockCode, quantity, BigDecimal.ZERO, "SELL_MARKET");
        }
        log.info("Executing market sell: {} x {}", stockCode, quantity);
        return restClient.placeSellOrder(stockCode, quantity, BigDecimal.ZERO, true);
    }

    /**
     * 지정가 매도
     */
    public KisOrderResponse sellLimit(String stockCode, int quantity, BigDecimal price) {
        if (!isLiveMode()) {
            return simulateOrder(stockCode, quantity, price, "SELL_LIMIT");
        }
        log.info("Executing limit sell: {} x {} @ {}", stockCode, quantity, price);
        return restClient.placeSellOrder(stockCode, quantity, price, false);
    }

    private boolean isLiveMode() {
        return stockProperties.getBot().getMode() == StockProperties.Bot.Mode.LIVE;
    }

    /**
     * PAPER / BACKTEST 모드용 인메모리 주문 시뮬레이터.
     * 항상 즉시 체결된 것으로 간주하고 주문 ID 만 픽션으로 만들어 반환한다.
     */
    private KisOrderResponse simulateOrder(String stockCode, int quantity, BigDecimal price, String label) {
        String orderId = StockTrade.SIMULATED_ORDER_ID_PREFIX + System.nanoTime();
        log.info("[{}] {} simulated: {} x {} @ {}",
            stockProperties.getBot().getMode(), label, stockCode, quantity, price);
        return KisOrderResponse.simulated(orderId);
    }

    /**
     * 주문 내역 조회
     */
    public KisOrderDetailResponse getOrderHistory(LocalDate date) {
        return restClient.getOrderHistory(date);
    }

    /**
     * 당일 주문 내역 조회
     */
    public KisOrderDetailResponse getTodayOrders() {
        return getOrderHistory(LocalDate.now());
    }

    // ========== Utility ==========

    /**
     * API 설정 정보 요약
     */
    public String getConfigSummary() {
        boolean configured = isConfigured();
        boolean authenticated = isAuthenticated();
        String mode = stockProperties.getKis().isProduction() ? "실전" : "모의";

        return String.format("KIS API [%s] - Configured: %s, Authenticated: %s",
            mode, configured, authenticated);
    }
}
