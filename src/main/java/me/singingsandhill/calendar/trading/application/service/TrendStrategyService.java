package me.singingsandhill.calendar.trading.application.service;

import me.singingsandhill.calendar.trading.domain.event.TradingEventLevel;
import me.singingsandhill.calendar.trading.domain.position.EntrySource;
import me.singingsandhill.calendar.trading.domain.position.Position;
import me.singingsandhill.calendar.trading.domain.position.PositionRepository;
import me.singingsandhill.calendar.trading.domain.position.PositionStatus;
import me.singingsandhill.calendar.trading.domain.regime.MarketRegime;
import me.singingsandhill.calendar.trading.domain.trade.TradeMode;
import me.singingsandhill.calendar.trading.infrastructure.api.BithumbApiClient;
import me.singingsandhill.calendar.trading.infrastructure.api.dto.BithumbAccountResponse;
import me.singingsandhill.calendar.trading.infrastructure.config.TradingProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 일봉 추세 전략의 판단 (ADR trading/strategy/0012) — 무엇을 팔고 살지만 정하고, 주문은 {@link TradingBotService} 가 낸다.
 *
 * 자금을 이동평균 수만큼의 몫으로 나누고 각 몫이 자기 이동평균만 따른다. 상태 기반이라 봇이 며칠 멈췄다 켜져도
 * 오늘 판정과 보유의 차이만 메우면 된다.
 */
@Service
public class TrendStrategyService {

    private static final Logger log = LoggerFactory.getLogger(TrendStrategyService.class);

    static final BigDecimal MIN_ORDER_AMOUNT = BigDecimal.valueOf(5000);
    private static final BigDecimal CASH_BUFFER = new BigDecimal("0.995");   // 수수료·반올림으로 잔고가 모자라지 않게

    private final DailyRegimeService dailyRegimeService;
    private final PositionRepository positionRepository;
    private final BithumbApiClient bithumbApiClient;
    private final TradingProperties tradingProperties;
    private final TradingEventService tradingEventService;
    private final Clock clock;

    /** 몫별 마지막 매수 시도일 — 체결 여부를 모르는 주문을 매분 되풀이하지 않도록 하루 한 번으로 제한한다. */
    private final Map<Integer, LocalDate> entryAttemptedOn = new ConcurrentHashMap<>();
    private volatile LocalDate reportedOn;

    public TrendStrategyService(DailyRegimeService dailyRegimeService,
                                PositionRepository positionRepository,
                                BithumbApiClient bithumbApiClient,
                                TradingProperties tradingProperties,
                                TradingEventService tradingEventService,
                                Clock clock) {
        this.dailyRegimeService = dailyRegimeService;
        this.positionRepository = positionRepository;
        this.bithumbApiClient = bithumbApiClient;
        this.tradingProperties = tradingProperties;
        this.tradingEventService = tradingEventService;
        this.clock = clock;
    }

    /** 추세를 이탈했거나 설정에서 빠진 이동평균의 포지션. 판정이 없거나 UNKNOWN 이면 그대로 둔다. */
    public List<Position> positionsToExit(String market) {
        Map<Integer, MarketRegime> states = dailyRegimeService.trendStates();
        if (states.isEmpty()) {
            return List.of();
        }
        reportOncePerDay(market, states);
        return openTrendPositions(market).stream()
                .filter(p -> states.getOrDefault(p.getTrendMaDays(), MarketRegime.BEAR) == MarketRegime.BEAR)
                .filter(p -> !p.isClosingAttempted() || p.shouldRetryClose())
                .toList();
    }

    /** 추세인데 비어 있고 오늘 아직 시도하지 않은 이동평균. LIVE 는 trend.live-approved 가 켜져 있어야 한다. */
    public List<Integer> sleevesToEnter(String market) {
        if (bithumbApiClient.isLive() && !tradingProperties.getTrend().isLiveApproved()) {
            log.debug("Trend entries blocked - LIVE without trading.trend.live-approved");
            return List.of();
        }
        LocalDate today = LocalDate.now(clock);
        List<Integer> held = openTrendPositions(market).stream().map(Position::getTrendMaDays).toList();
        return dailyRegimeService.trendStates().entrySet().stream()
                .filter(e -> e.getValue() == MarketRegime.BULL)
                .map(Map.Entry::getKey)
                .filter(maDays -> !held.contains(maDays))
                .filter(maDays -> !today.equals(entryAttemptedOn.get(maDays)))
                .toList();
    }

    public void markEntryAttempted(int maDays) {
        entryAttemptedOn.put(maDays, LocalDate.now(clock));
    }

    /**
     * 한 몫의 매수 금액 = 총자본 × max-exposure ÷ 몫 수 (남은 현금 이내). 조회 실패면 null.
     * PAPER 는 모의 매수가 실제 잔고를 줄이지 않으므로 KRW 잔고를 총자본으로 보고 보유 원금을 현금에서 뺀다.
     */
    public BigDecimal sleeveAmount(String market) {
        BithumbAccountResponse account = bithumbApiClient.getKrwBalance();
        Double price = bithumbApiClient.getCurrentPrice();
        if (account == null || price == null) {
            log.warn("Trend entry postponed - KRW balance or current price unavailable");
            return null;
        }
        BigDecimal krw = new BigDecimal(account.balance());
        List<Position> open = openTrendPositions(market);
        BigDecimal equity;
        BigDecimal cash;
        if (bithumbApiClient.isLive()) {
            equity = krw.add(open.stream().map(p -> p.getEntryVolume().multiply(BigDecimal.valueOf(price)))
                    .reduce(BigDecimal.ZERO, BigDecimal::add));
            cash = krw;
        } else {
            equity = krw;
            cash = krw.subtract(open.stream().map(Position::getEntryAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
        }
        TradingProperties.Trend config = tradingProperties.getTrend();
        BigDecimal target = equity.multiply(BigDecimal.valueOf(config.getMaxExposure()))
                .divide(BigDecimal.valueOf(config.getMaDays().size()), 0, RoundingMode.DOWN);
        return target.min(cash.multiply(CASH_BUFFER)).setScale(0, RoundingMode.DOWN);
    }

    private List<Position> openTrendPositions(String market) {
        TradeMode mode = TradeMode.fromName(tradingProperties.getBot().getMode().name());
        return positionRepository.findByMarketAndStatus(market, PositionStatus.OPEN).stream()
                .filter(p -> p.getEntrySource() == EntrySource.TREND && mode.includes(p.getMode()))
                .toList();
    }

    private void reportOncePerDay(String market, Map<Integer, MarketRegime> states) {
        LocalDate today = LocalDate.now(clock);
        if (today.equals(reportedOn)) {
            return;
        }
        reportedOn = today;
        String summary = states.entrySet().stream()
                .map(e -> "MA" + e.getKey() + " " + switch (e.getValue()) {
                    case BULL -> "보유";
                    case BEAR -> "현금";
                    case UNKNOWN -> "판단 보류";
                })
                .collect(Collectors.joining(", "));
        boolean blocked = bithumbApiClient.isLive() && !tradingProperties.getTrend().isLiveApproved();
        tradingEventService.record(TradingEventLevel.NOTICE, "TREND_DECISION", market,
                "오늘의 일봉 추세 판정 — " + summary + (blocked ? " (LIVE 미승인이라 매수하지 않음)" : ""));
    }
}
