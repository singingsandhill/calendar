package me.singingsandhill.calendar.trading.application.service;

import me.singingsandhill.calendar.trading.domain.event.TradingEvent;
import me.singingsandhill.calendar.trading.domain.event.TradingEventLevel;
import me.singingsandhill.calendar.trading.domain.position.EntrySource;
import me.singingsandhill.calendar.trading.domain.position.Position;
import me.singingsandhill.calendar.trading.domain.position.PositionRepository;
import me.singingsandhill.calendar.trading.domain.position.PositionStatus;
import me.singingsandhill.calendar.trading.domain.regime.DailyBar;
import me.singingsandhill.calendar.trading.domain.regime.MarketRegime;
import me.singingsandhill.calendar.trading.domain.regime.RegimePoint;
import me.singingsandhill.calendar.trading.domain.trade.TradeMode;
import me.singingsandhill.calendar.trading.infrastructure.api.BithumbApiClient;
import me.singingsandhill.calendar.trading.infrastructure.api.dto.BithumbAccountResponse;
import me.singingsandhill.calendar.trading.infrastructure.config.TradingProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 일봉 추세 판단 카드 — 몫별 판정, 봇 자본과 장기 보유분 분리, 8주 검증 (ADR stock/observability/0006). */
class TrendDashboardServiceTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDate START = LocalDate.of(2026, 12, 27);

    private final DailyRegimeService regime = mock(DailyRegimeService.class);
    private final PositionRepository positions = mock(PositionRepository.class);
    private final BithumbApiClient api = mock(BithumbApiClient.class);
    private final TradingEventService events = mock(TradingEventService.class);
    private final TradingProperties props = new TradingProperties();
    private TrendDashboardService service;

    /** 한국 시각을 JVM 시간대 저장값으로 (운영처럼 UTC JVM 이어도 같은 결과가 나오게) */
    private static LocalDateTime stored(LocalDate d, int h, int m) {
        return d.atTime(h, m).atZone(KST).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
    }

    @BeforeEach
    void setUp() {
        props.getBot().setMarket("KRW-BTC");
        props.getBot().setMode(TradingProperties.Bot.Mode.PAPER);
        props.getBot().setStrategy(TradingProperties.Bot.Strategy.DAILY_TREND);
        Clock clock = Clock.fixed(ZonedDateTime.of(2027, 1, 3, 10, 0, 0, 0, KST).toInstant(), KST);
        service = new TrendDashboardService(regime, positions, api, props, events, clock);

        List<DailyBar> bars = new ArrayList<>();
        for (LocalDate d = LocalDate.of(2026, 12, 20); !d.isAfter(LocalDate.of(2027, 1, 2)); d = d.plusDays(1)) {
            bars.add(new DailyBar(d, new BigDecimal("100000000"), new BigDecimal("101000000"),
                new BigDecimal("99000000"), new BigDecimal("100000000")));
        }
        Map<Integer, List<RegimePoint>> paths = new LinkedHashMap<>();
        for (int ma : List.of(20, 30, 40, 50, 60)) {
            paths.put(ma, List.of(new RegimePoint(LocalDate.of(2027, 1, 2), ma == 20 ? MarketRegime.BULL : MarketRegime.BEAR,
                new BigDecimal("100000000"), new BigDecimal(ma == 20 ? "98000000" : "103000000"))));
        }
        when(regime.trendSnapshot()).thenReturn(new DailyRegimeService.TrendSnapshot(bars, paths, 0.01));
        when(api.getCurrentPrice()).thenReturn(102_000_000d);
        when(api.isLive()).thenReturn(false);
        when(api.getKrwBalance()).thenReturn(new BithumbAccountResponse("KRW", "90000", "0", null, null, "KRW"));
        when(api.getCoinBalance()).thenReturn(new BithumbAccountResponse("BTC", "0.0006", "0", null, null, "KRW"));

        Position held = new Position(1L, "KRW-BTC", PositionStatus.OPEN,
            new BigDecimal("100100000"), new BigDecimal("0.0001"), new BigDecimal("10010"),
            null, null, null, null, null, null, null, null, null, false, null,
            stored(LocalDate.of(2026, 12, 27), 13, 33), null, null, BigDecimal.ZERO, null, null);
        held.setEntrySource(EntrySource.TREND);
        held.setMode(TradeMode.PAPER);
        held.setTrendMaDays(20);
        when(positions.findByMarketAndStatus("KRW-BTC", PositionStatus.OPEN)).thenReturn(List.of(held));
        when(positions.findByMarketAndStatus("KRW-BTC", PositionStatus.CLOSED)).thenReturn(List.of());

        List<TradingEvent> decisions = new ArrayList<>();
        for (LocalDate d = START; !d.isAfter(LocalDate.of(2027, 1, 3)); d = d.plusDays(1)) {
            if (!d.equals(LocalDate.of(2026, 12, 30))) {
                decisions.add(new TradingEvent(null, TradingEventLevel.OK, "TREND_DECISION", "KRW-BTC", "", null,
                    stored(d, 0, 5)));
            }
        }
        when(events.findByEventTypeSince(eq("TREND_DECISION"), any())).thenReturn(decisions);
    }

    @Test
    void sleevesShowStateBandAndHeldPnl() {
        var s = service.status();

        assertThat(s.sleeves()).hasSize(5);
        var ma20 = s.sleeves().get(0);
        assertThat(ma20.state()).isEqualTo("BULL");
        assertThat(ma20.upper()).isEqualByComparingTo("98980000");
        assertThat(ma20.lower()).isEqualByComparingTo("97020000");
        assertThat(ma20.positionId()).isEqualTo(1L);
        assertThat(ma20.unrealizedPnl()).isEqualByComparingTo("190");      // (102.0M - 100.1M) × 0.0001
        assertThat(ma20.openedAt().toString()).isEqualTo("2026-12-27T13:33+09:00");
        assertThat(s.sleeves().get(1).state()).isEqualTo("BEAR");
        assertThat(s.sleeves().get(1).positionId()).isNull();
        assertThat(s.nextDecisionAt().toString()).isEqualTo("2027-01-04T00:05+09:00");
    }

    @Test
    void paperCapitalIsKrwAndAccountCoinIsLongTermHolding() {
        var c = service.status().capital();
        assertThat(c.botCapital()).isEqualByComparingTo("90000");
        assertThat(c.longTermCoinVolume()).isEqualByComparingTo("0.0006");   // PAPER 포지션은 계좌 코인이 아니다
        assertThat(c.longTermCoinValue()).isEqualByComparingTo("61200");
        assertThat(c.exposurePercent()).isEqualByComparingTo("11.1");       // 10,010 / 90,000
        assertThat(c.maxExposurePercent()).isEqualByComparingTo("80");
    }

    @Test
    void verificationCountsDaysMissingDecisionsAndFillGap() {
        var v = service.status().verification();
        assertThat(v.day()).isEqualTo(8);
        assertThat(v.totalDays()).isEqualTo(56);
        assertThat(v.endDate()).isEqualTo(LocalDate.of(2027, 2, 21));
        assertThat(v.missingDecisionDays()).containsExactly(LocalDate.of(2026, 12, 30));
        assertThat(v.decisionDays()).isEqualTo(7);
        assertThat(v.fillSamples()).isEqualTo(1);
        assertThat(v.averageFillGapPercent()).isEqualByComparingTo("0.100");   // 100.1M vs 시가 100M
    }

    @Test
    void performanceComparesWithBuyAndHold() {
        var p = service.performance();
        assertThat(p.since()).isEqualTo(START);
        assertThat(p.closed().trades()).isZero();
        assertThat(p.unrealizedPnl()).isEqualByComparingTo("190");
        assertThat(p.buyAndHoldPercent()).isNotEmpty();
        assertThat(p.buyAndHoldPercent().get(p.buyAndHoldPercent().size() - 1).value()).isEqualByComparingTo("2.00");
        assertThat(p.exposurePercent()).hasSize(8);
    }

    @Test
    void chartHasBarsMovingAveragesAndBuyMarker() {
        var c = service.chart(120);
        assertThat(c.bars()).hasSize(14);
        assertThat(c.movingAverages()).containsKeys(20, 60);
        assertThat(c.markers()).singleElement().satisfies(m -> {
            assertThat(m.side()).isEqualTo("BUY");
            assertThat(m.maDays()).isEqualTo(20);
            assertThat(m.date()).isEqualTo(LocalDate.of(2026, 12, 27));
        });
    }
}
