package me.singingsandhill.calendar.trading.application.service;

import me.singingsandhill.calendar.trading.domain.account.AccountSnapshotRepository;
import me.singingsandhill.calendar.trading.domain.event.TradingEventLevel;
import me.singingsandhill.calendar.trading.domain.position.CloseReason;
import me.singingsandhill.calendar.trading.domain.position.EntrySource;
import me.singingsandhill.calendar.trading.domain.position.Position;
import me.singingsandhill.calendar.trading.domain.position.PositionRepository;
import me.singingsandhill.calendar.trading.domain.signal.Signal;
import me.singingsandhill.calendar.trading.domain.signal.SignalType;
import me.singingsandhill.calendar.trading.domain.trade.TradeRepository;
import me.singingsandhill.calendar.trading.infrastructure.api.BithumbApiClient;
import me.singingsandhill.calendar.trading.infrastructure.api.dto.BithumbOrderResponse;
import me.singingsandhill.calendar.trading.infrastructure.config.TradingProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 매매 루프의 일봉 추세 단계 — 1분봉 매매를 대신하고, 매도가 먼저, 복구 모드는 매도만 (ADR trading/strategy/0012). */
class TradingBotServiceTrendTest {

    private static final String MARKET = "KRW-BTC";

    private final CandleService candles = mock(CandleService.class);
    private final SignalService signals = mock(SignalService.class);
    private final RiskManagementService risk = mock(RiskManagementService.class);
    private final RebalanceService rebalance = mock(RebalanceService.class);
    private final BithumbApiClient api = mock(BithumbApiClient.class);
    private final TradeRepository trades = mock(TradeRepository.class);
    private final PositionRepository positions = mock(PositionRepository.class);
    private final TradingEventService events = mock(TradingEventService.class);
    private final TrendStrategyService trend = mock(TrendStrategyService.class);
    private final TradingProperties props = new TradingProperties();
    private TradingBotService service;

    @BeforeEach
    void setUp() {
        props.getBot().setEnabled(true);
        props.getBot().setMarket(MARKET);
        props.getBot().setStrategy(TradingProperties.Bot.Strategy.DAILY_TREND);
        when(api.getCurrentPrice()).thenReturn(100_000_000.0);
        when(trend.positionsToExit(MARKET)).thenReturn(List.of());
        when(trend.sleevesToEnter(MARKET)).thenReturn(List.of());
        when(trend.sleeveAmount(MARKET)).thenReturn(new BigDecimal("15000"));
        BithumbOrderResponse.TradeDetail fill = new BithumbOrderResponse.TradeDetail(
                MARKET, "t", "100000000", "0.00015", "15000", "bid", null);
        when(api.placeMarketBuyOrder(any())).thenReturn(new BithumbOrderResponse("u-1", "bid", "price", "100000000",
                "done", MARKET, null, "0.00015", "0", "0", "0", "6", "0", "0.00015", 1, List.of(fill)));
        // 강한 1분봉 매수 신호가 있어도 추세 전략에서는 매매로 이어지면 안 된다
        Signal strongBuy = mock(Signal.class);
        when(strongBuy.getTotalScore()).thenReturn(80);
        when(strongBuy.getSignalType()).thenReturn(SignalType.BUY);
        when(signals.generateSignal(MARKET)).thenReturn(strongBuy);
        service = new TradingBotService(candles, signals, mock(IndicatorService.class), risk, rebalance, api, trades,
                positions, props, events, mock(TradingCircuitBreaker.class), mock(AccountSnapshotRepository.class),
                mock(PlatformTransactionManager.class), mock(DailyRegimeService.class), trend);
    }

    private static Position held() {
        return Position.open(MARKET, new BigDecimal("90000000"), new BigDecimal("0.0002"), null, null);
    }

    @Test
    void minuteSignalAndRebalancingNeverTrade() {
        service.start();
        service.executeTradeLoop();

        verify(signals).generateSignal(MARKET);
        verify(api, never()).placeMarketBuyOrder(any());
        verifyNoInteractions(rebalance);
    }

    @Test
    void sellsBrokenSleeveBeforeBuying() {
        Position broken = held();
        when(trend.positionsToExit(MARKET)).thenReturn(List.of(broken));
        when(trend.sleevesToEnter(MARKET)).thenReturn(List.of(20));

        service.start();
        service.executeTradeLoop();

        InOrder order = inOrder(risk, api);
        order.verify(risk).closePosition(eq(broken), any(), eq(CloseReason.TREND_EXIT));
        order.verify(api).placeMarketBuyOrder(new BigDecimal("15000"));
    }

    @Test
    void buyOpensTrendPositionWithoutStops() {
        when(trend.sleevesToEnter(MARKET)).thenReturn(List.of(20));

        service.start();
        service.executeTradeLoop();

        ArgumentCaptor<Position> saved = ArgumentCaptor.forClass(Position.class);
        verify(positions).save(saved.capture());
        assertThat(saved.getValue().getEntrySource()).isEqualTo(EntrySource.TREND);
        assertThat(saved.getValue().getTrendMaDays()).isEqualTo(20);
        assertThat(saved.getValue().getEntryVolume()).isEqualByComparingTo("0.00015");
        assertThat(saved.getValue().getStopLossPrice()).isNull();
        verify(trend).markEntryAttempted(20);
    }

    @Test
    void unconfirmedBuyIsReportedAndCountsAsAttempt() {
        when(trend.sleevesToEnter(MARKET)).thenReturn(List.of(20));
        when(api.placeMarketBuyOrder(any())).thenReturn(null);

        service.start();
        service.executeTradeLoop();

        verify(trend).markEntryAttempted(20);
        verify(positions, never()).save(any());
        verify(events).record(eq(TradingEventLevel.CRITICAL), eq("TREND_ENTRY_UNCONFIRMED"), eq(MARKET), anyString());
    }

    @Test
    void amountBelowMinimumIsSkipped() {
        when(trend.sleevesToEnter(MARKET)).thenReturn(List.of(20));
        when(trend.sleeveAmount(MARKET)).thenReturn(new BigDecimal("4999"));

        service.start();
        service.executeTradeLoop();

        verify(api, never()).placeMarketBuyOrder(any());
    }

    @Test
    void balanceFailureLeavesSleeveForNextTick() {
        when(trend.sleevesToEnter(MARKET)).thenReturn(List.of(20));
        when(trend.sleeveAmount(MARKET)).thenReturn(null);

        service.start();
        service.executeTradeLoop();

        verify(trend, never()).markEntryAttempted(20);
    }

    @Test
    void recoveryModeSellsButDoesNotBuy() {
        Position broken = held();
        when(positions.countByMarketAndStatus(any(), any())).thenReturn(1L);
        when(positions.findByMarketAndStatusAndClosedAtBetween(any(), any(), any(), any())).thenReturn(List.of());
        when(trend.positionsToExit(MARKET)).thenReturn(List.of(broken));
        when(trend.sleevesToEnter(MARKET)).thenReturn(List.of(20));

        service.resumeProtectionOnStartup();
        service.executeTradeLoop();

        verify(risk).closePosition(eq(broken), any(), eq(CloseReason.TREND_EXIT));
        verify(api, never()).placeMarketBuyOrder(any());
    }

    @Test
    void staleMinuteCandlesDoNotBlockTrend() {
        when(candles.fetchAndSaveCandles()).thenThrow(new RuntimeException("timeout"));
        when(trend.sleevesToEnter(MARKET)).thenReturn(List.of(20));

        service.start();
        service.executeTradeLoop();

        verify(api).placeMarketBuyOrder(any());
    }
}
