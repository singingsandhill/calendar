package me.singingsandhill.calendar.trading.application.service;

import me.singingsandhill.calendar.trading.domain.position.EntrySource;
import me.singingsandhill.calendar.trading.domain.position.Position;
import me.singingsandhill.calendar.trading.domain.position.PositionRepository;
import me.singingsandhill.calendar.trading.domain.regime.MarketRegime;
import me.singingsandhill.calendar.trading.domain.trade.TradeMode;
import me.singingsandhill.calendar.trading.infrastructure.api.BithumbApiClient;
import me.singingsandhill.calendar.trading.infrastructure.api.dto.BithumbAccountResponse;
import me.singingsandhill.calendar.trading.infrastructure.config.TradingProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 일봉 추세 전략 판단 — 몫별 매수·매도 대상, 주문 금액, LIVE 승인 (ADR trading/strategy/0012). */
class TrendStrategyServiceTest {

    private static final String MARKET = "KRW-BTC";
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final DailyRegimeService regime = mock(DailyRegimeService.class);
    private final PositionRepository positions = mock(PositionRepository.class);
    private final BithumbApiClient api = mock(BithumbApiClient.class);
    private final TradingEventService events = mock(TradingEventService.class);
    private final TradingProperties props = new TradingProperties();
    private Clock clock = clockOn(LocalDate.of(2026, 12, 26));
    private TrendStrategyService service;

    private static Clock clockOn(LocalDate day) {
        return Clock.fixed(day.atTime(9, 0).atZone(KST).toInstant(), KST);
    }

    @BeforeEach
    void setUp() {
        props.getTrend().setMaDays(List.of(20, 60));
        when(api.getKrwBalance()).thenReturn(new BithumbAccountResponse("KRW", "100000", "0", null, null, "KRW"));
        when(api.getCurrentPrice()).thenReturn(100_000_000.0);
        when(positions.findByMarketAndStatus(any(), any())).thenReturn(List.of());
        service = new TrendStrategyService(regime, positions, api, props, events, clock);
    }

    private static Position trend(Integer maDays, String price, String volume, TradeMode mode) {
        Position p = Position.open(MARKET, new BigDecimal(price), new BigDecimal(volume), null, null);
        p.setEntrySource(EntrySource.TREND);
        p.setTrendMaDays(maDays);
        p.setMode(mode);
        return p;
    }

    private void hold(Position... held) {
        when(positions.findByMarketAndStatus(any(), any())).thenReturn(List.of(held));
    }

    @Test
    void exitsOnlySleevesWhoseTrendBroke() {
        Position ma20 = trend(20, "100000000", "0.0001", TradeMode.PAPER);
        Position ma60 = trend(60, "100000000", "0.0001", TradeMode.PAPER);
        hold(ma20, ma60);
        when(regime.trendStates()).thenReturn(Map.of(20, MarketRegime.BEAR, 60, MarketRegime.BULL));

        assertThat(service.positionsToExit(MARKET)).containsExactly(ma20);
    }

    @Test
    void holdsWhenDecisionIsUnavailable() {
        hold(trend(20, "100000000", "0.0001", TradeMode.PAPER));

        when(regime.trendStates()).thenReturn(Map.of());
        assertThat(service.positionsToExit(MARKET)).isEmpty();

        when(regime.trendStates()).thenReturn(Map.of(20, MarketRegime.UNKNOWN));
        assertThat(service.positionsToExit(MARKET)).isEmpty();
    }

    @Test
    void ignoresPositionsOfOtherSourcesAndModes() {
        Position manual = trend(null, "100000000", "0.0001", TradeMode.PAPER);
        manual.setEntrySource(EntrySource.MANUAL);
        hold(manual, trend(20, "100000000", "0.0001", TradeMode.LIVE));
        when(regime.trendStates()).thenReturn(Map.of(20, MarketRegime.BEAR, 60, MarketRegime.BEAR));

        assertThat(service.positionsToExit(MARKET)).isEmpty();
    }

    @Test
    void entersEmptyBullSleevesOncePerDay() {
        hold(trend(60, "100000000", "0.0001", TradeMode.PAPER));
        when(regime.trendStates()).thenReturn(Map.of(20, MarketRegime.BULL, 60, MarketRegime.BULL));

        assertThat(service.sleevesToEnter(MARKET)).containsExactly(20);
        service.markEntryAttempted(20);
        assertThat(service.sleevesToEnter(MARKET)).isEmpty();
    }

    @Test
    void liveNeedsExplicitApprovalToEnterButNotToExit() {
        props.getBot().setMode(TradingProperties.Bot.Mode.LIVE);
        when(api.isLive()).thenReturn(true);
        Position held = trend(60, "100000000", "0.0001", TradeMode.LIVE);
        hold(held);
        when(regime.trendStates()).thenReturn(Map.of(20, MarketRegime.BULL, 60, MarketRegime.BEAR));

        assertThat(service.sleevesToEnter(MARKET)).isEmpty();
        assertThat(service.positionsToExit(MARKET)).containsExactly(held);

        props.getTrend().setLiveApproved(true);
        assertThat(service.sleevesToEnter(MARKET)).containsExactly(20);
    }

    @Test
    void sleeveIsEqualShareOfExposureCap() {
        // 100,000 × 0.8 ÷ 2
        assertThat(service.sleeveAmount(MARKET)).isEqualByComparingTo("40000");
    }

    @Test
    void liveEquityIncludesHeldCoins() {
        when(api.isLive()).thenReturn(true);
        props.getBot().setMode(TradingProperties.Bot.Mode.LIVE);
        hold(trend(60, "90000000", "0.001", TradeMode.LIVE));   // 현재가 1억 → 100,000원

        // (현금 100,000 + 코인 100,000) × 0.8 ÷ 2 = 80,000
        assertThat(service.sleeveAmount(MARKET)).isEqualByComparingTo("80000");
    }

    @Test
    void amountNeverExceedsRemainingCash() {
        hold(trend(60, "100000000", "0.0008", TradeMode.PAPER));   // 모의 보유 80,000원 → 남은 현금 20,000원

        assertThat(service.sleeveAmount(MARKET)).isEqualByComparingTo("19900");
    }

    @Test
    void balanceFailureReturnsNull() {
        when(api.getKrwBalance()).thenReturn(null);

        assertThat(service.sleeveAmount(MARKET)).isNull();
    }

    @Test
    void reportsDecisionOncePerDay() {
        when(regime.trendStates()).thenReturn(Map.of(20, MarketRegime.BULL));

        service.positionsToExit(MARKET);
        service.positionsToExit(MARKET);

        verify(events, times(1)).record(any(), eq("TREND_DECISION"), eq(MARKET), contains("MA20 보유"));
        verify(events, times(1)).record(any(), anyString(), anyString(), anyString());
    }
}
