package me.singingsandhill.calendar.trading.application.service;

import me.singingsandhill.calendar.common.application.stats.TradeStats;
import me.singingsandhill.calendar.common.presentation.time.ServerTime;
import me.singingsandhill.calendar.trading.domain.event.TradingEvent;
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
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * 일봉 추세 전략 대시보드 조회 (ADR stock/observability/0006) — 매매에는 관여하지 않는 읽기 전용 집계.
 *
 * <ul>
 *   <li>이동평균 몫별 판정(어제 종가 vs MA ±밴드)과 보유 포지션</li>
 *   <li>봇 자본과 계좌의 분리 — PAPER 는 모의 매수가 실제 잔고를 줄이지 않으므로 KRW 잔고를 봇 자본으로 보고(TrendStrategyService 와 같음),
 *       계좌 BTC 는 전부 장기 보유분이다. LIVE 는 계좌 BTC 에서 봇 포지션 수량을 뺀 나머지가 장기 보유분.</li>
 *   <li>PAPER 검증 진행 — 시작일부터 몇 일째인지, 판정 이벤트가 빠진 날, 체결가와 그날 시가 차이</li>
 *   <li>누적 손익 곡선(청산 + 현재 평가), 그냥 들고 있었을 때(Buy &amp; Hold), 비중 추이</li>
 * </ul>
 */
@Service
public class TrendDashboardService {

    static final LocalTime DECISION_TIME = LocalTime.of(0, 5);
    static final String DECISION_EVENT = "TREND_DECISION";

    private final DailyRegimeService dailyRegimeService;
    private final PositionRepository positionRepository;
    private final BithumbApiClient bithumbApiClient;
    private final TradingProperties tradingProperties;
    private final TradingEventService tradingEventService;
    private final Clock clock;

    public TrendDashboardService(DailyRegimeService dailyRegimeService, PositionRepository positionRepository,
                                 BithumbApiClient bithumbApiClient, TradingProperties tradingProperties,
                                 TradingEventService tradingEventService, Clock clock) {
        this.dailyRegimeService = dailyRegimeService;
        this.positionRepository = positionRepository;
        this.bithumbApiClient = bithumbApiClient;
        this.tradingProperties = tradingProperties;
        this.tradingEventService = tradingEventService;
        this.clock = clock;
    }

    // ==================== DTO ====================

    public record Sleeve(int maDays, LocalDate basisDate, BigDecimal close, BigDecimal movingAverage,
                         BigDecimal upper, BigDecimal lower, String state, BigDecimal distancePercent,
                         Long positionId, BigDecimal entryPrice, BigDecimal entryAmount, OffsetDateTime openedAt,
                         BigDecimal unrealizedPnl, BigDecimal unrealizedPercent) {}

    public record Capital(String mode, BigDecimal botCapital, BigDecimal botPositionsValue, BigDecimal exposurePercent,
                          BigDecimal maxExposurePercent, BigDecimal accountTotal, BigDecimal longTermCoinVolume,
                          BigDecimal longTermCoinValue, BigDecimal currentPrice) {}

    public record Verification(LocalDate startDate, LocalDate endDate, long day, long totalDays,
                               List<LocalDate> missingDecisionDays, int decisionDays,
                               BigDecimal averageFillGapPercent, int fillSamples) {}

    public record Status(String market, String strategy, String mode, boolean liveApproved,
                         OffsetDateTime nextDecisionAt, List<Sleeve> sleeves, Capital capital,
                         Verification verification) {}

    public record Bar(LocalDate date, BigDecimal open, BigDecimal high, BigDecimal low, BigDecimal close) {}

    public record MaPoint(LocalDate date, BigDecimal value) {}

    public record Marker(LocalDate date, String side, int maDays, BigDecimal price) {}

    public record Chart(List<Bar> bars, Map<Integer, List<MaPoint>> movingAverages, List<Marker> markers) {}

    public record ValuePoint(OffsetDateTime time, BigDecimal value) {}

    public record Performance(LocalDate since, TradeStats.Summary closed, BigDecimal unrealizedPnl,
                              BigDecimal botCapital, List<ValuePoint> buyAndHoldPercent,
                              List<ValuePoint> exposurePercent) {}

    // ==================== 조회 ====================

    public Status status() {
        String market = tradingProperties.getBot().getMarket();
        TradingProperties.Trend config = tradingProperties.getTrend();
        DailyRegimeService.TrendSnapshot snap = dailyRegimeService.trendSnapshot();
        List<Position> open = trendPositions(market, PositionStatus.OPEN);
        BigDecimal price = currentPrice();

        List<Sleeve> sleeves = new ArrayList<>();
        BigDecimal hyst = BigDecimal.valueOf(snap.hysteresisPct());
        for (Integer maDays : config.getMaDays()) {
            List<RegimePoint> path = snap.paths().getOrDefault(maDays, List.of());
            RegimePoint last = path.isEmpty() ? null : path.get(path.size() - 1);
            BigDecimal ma = last != null ? last.movingAverage() : null;
            Position held = open.stream().filter(p -> Objects.equals(p.getTrendMaDays(), maDays)).findFirst().orElse(null);
            BigDecimal unreal = null;
            BigDecimal unrealPct = null;
            if (held != null && price != null && held.getEntryPrice() != null && held.getEntryVolume() != null) {
                unreal = price.subtract(held.getEntryPrice()).multiply(held.getEntryVolume()).setScale(0, RoundingMode.HALF_UP);
                unrealPct = price.divide(held.getEntryPrice(), 6, RoundingMode.HALF_UP).subtract(BigDecimal.ONE)
                    .multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP);
            }
            sleeves.add(new Sleeve(maDays,
                last != null ? last.date() : null,
                last != null ? last.close() : null,
                ma != null ? ma.setScale(0, RoundingMode.HALF_UP) : null,
                ma != null ? ma.multiply(BigDecimal.ONE.add(hyst)).setScale(0, RoundingMode.HALF_UP) : null,
                ma != null ? ma.multiply(BigDecimal.ONE.subtract(hyst)).setScale(0, RoundingMode.HALF_UP) : null,
                last != null ? last.regime().name() : MarketRegime.UNKNOWN.name(),
                ma != null && ma.signum() > 0 ? last.close().divide(ma, 6, RoundingMode.HALF_UP).subtract(BigDecimal.ONE)
                    .multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP) : null,
                held != null ? held.getId() : null,
                held != null ? held.getEntryPrice() : null,
                held != null ? held.getEntryAmount() : null,
                held != null ? ServerTime.kst(held.getOpenedAt()) : null,
                unreal, unrealPct));
        }

        return new Status(market, tradingProperties.getBot().getStrategy().name(),
            tradingProperties.getBot().getMode().name(), config.isLiveApproved(),
            nextDecisionAt(), sleeves, capital(open, price), verification(market, snap));
    }

    public Chart chart(int days) {
        String market = tradingProperties.getBot().getMarket();
        DailyRegimeService.TrendSnapshot snap = dailyRegimeService.trendSnapshot();
        List<DailyBar> bars = snap.bars();
        int from = Math.max(0, bars.size() - Math.max(30, Math.min(days, 200)));
        LocalDate firstDate = bars.isEmpty() ? null : bars.get(from).date();
        List<Bar> out = bars.subList(from, bars.size()).stream()
            .map(b -> new Bar(b.date(), b.open(), b.high(), b.low(), b.close())).toList();
        Map<Integer, List<MaPoint>> mas = new java.util.LinkedHashMap<>();
        snap.paths().forEach((maDays, path) -> mas.put(maDays, path.stream()
            .filter(p -> p.movingAverage() != null && (firstDate == null || !p.date().isBefore(firstDate)))
            .map(p -> new MaPoint(p.date(), p.movingAverage().setScale(0, RoundingMode.HALF_UP))).toList()));
        List<Marker> markers = new ArrayList<>();
        List<Position> all = new ArrayList<>(trendPositions(market, PositionStatus.OPEN));
        all.addAll(trendPositions(market, PositionStatus.CLOSED));
        for (Position p : all) {
            int ma = p.getTrendMaDays() != null ? p.getTrendMaDays() : 0;
            if (p.getOpenedAt() != null) {
                markers.add(new Marker(ServerTime.kstLocal(p.getOpenedAt()).toLocalDate(), "BUY", ma, p.getEntryPrice()));
            }
            if (p.getClosedAt() != null) {
                markers.add(new Marker(ServerTime.kstLocal(p.getClosedAt()).toLocalDate(), "SELL", ma, p.getExitPrice()));
            }
        }
        markers.sort(Comparator.comparing(Marker::date));
        return new Chart(out, mas, markers);
    }

    public Performance performance() {
        String market = tradingProperties.getBot().getMarket();
        LocalDate since = tradingProperties.getTrend().getPaperStartDate();
        List<Position> closed = trendPositions(market, PositionStatus.CLOSED).stream()
            .filter(p -> p.getOpenedAt() != null && !ServerTime.kstLocal(p.getOpenedAt()).toLocalDate().isBefore(since))
            .toList();
        List<Position> open = trendPositions(market, PositionStatus.OPEN);
        BigDecimal price = currentPrice();
        TradeStats.Summary summary = TradeStats.of(closed.stream()
            .map(p -> new TradeStats.ClosedTrade(ServerTime.kst(p.getClosedAt()), p.getRealizedPnl(),
                p.getRealizedPnlPct(), p.getTotalFees()))
            .toList());
        BigDecimal unreal = price == null ? BigDecimal.ZERO : open.stream()
            .filter(p -> p.getEntryPrice() != null && p.getEntryVolume() != null)
            .map(p -> price.subtract(p.getEntryPrice()).multiply(p.getEntryVolume()))
            .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(0, RoundingMode.HALF_UP);

        DailyRegimeService.TrendSnapshot snap = dailyRegimeService.trendSnapshot();
        List<ValuePoint> bh = new ArrayList<>();
        DailyBar base = snap.bars().stream().filter(b -> b.date().isBefore(since))
            .reduce((a, b) -> b).orElse(null);
        if (base != null) {
            for (DailyBar b : snap.bars()) {
                if (!b.date().isBefore(since)) {
                    bh.add(new ValuePoint(b.date().plusDays(1).atStartOfDay().atZone(ServerTime.KST).toOffsetDateTime(),
                        pct(b.close(), base.close())));
                }
            }
            if (price != null) {
                bh.add(new ValuePoint(OffsetDateTime.now(clock.withZone(ServerTime.KST)), pct(price, base.close())));
            }
        }

        BigDecimal capital = botCapital(open, price, balance(bithumbApiClient.getKrwBalance()));
        List<ValuePoint> exposure = new ArrayList<>();
        List<Position> all = new ArrayList<>(open);
        all.addAll(closed);
        LocalDate today = LocalDate.now(clock);
        if (capital != null && capital.signum() > 0) {
            for (LocalDate d = since; !d.isAfter(today); d = d.plusDays(1)) {
                LocalDateTime endOfDay = d.plusDays(1).atStartOfDay();
                BigDecimal invested = all.stream()
                    .filter(p -> p.getOpenedAt() != null && ServerTime.kstLocal(p.getOpenedAt()).isBefore(endOfDay))
                    .filter(p -> p.getClosedAt() == null || !ServerTime.kstLocal(p.getClosedAt()).isBefore(endOfDay))
                    .map(p -> p.getEntryAmount() != null ? p.getEntryAmount() : BigDecimal.ZERO)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
                exposure.add(new ValuePoint(d.atStartOfDay().atZone(ServerTime.KST).toOffsetDateTime(),
                    invested.multiply(BigDecimal.valueOf(100)).divide(capital, 1, RoundingMode.HALF_UP)));
            }
        }
        return new Performance(since, summary, unreal, capital, bh, exposure);
    }

    // ==================== 내부 ====================

    private Capital capital(List<Position> open, BigDecimal price) {
        BigDecimal krw = balance(bithumbApiClient.getKrwBalance());
        BigDecimal coin = balance(bithumbApiClient.getCoinBalance());
        BigDecimal botVolume = open.stream().map(Position::getEntryVolume).filter(Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal botValue = price == null ? null : botVolume.multiply(price).setScale(0, RoundingMode.HALF_UP);
        BigDecimal capital = botCapital(open, price, krw);
        boolean live = bithumbApiClient.isLive();
        BigDecimal longTermVolume = coin == null ? null : (live ? coin.subtract(botVolume).max(BigDecimal.ZERO) : coin);
        BigDecimal longTermValue = longTermVolume == null || price == null ? null
            : longTermVolume.multiply(price).setScale(0, RoundingMode.HALF_UP);
        BigDecimal accountTotal = krw == null || coin == null || price == null ? null
            : krw.add(coin.multiply(price)).setScale(0, RoundingMode.HALF_UP);
        BigDecimal invested = open.stream().map(Position::getEntryAmount).filter(Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal exposure = capital == null || capital.signum() == 0 ? null
            : invested.multiply(BigDecimal.valueOf(100)).divide(capital, 1, RoundingMode.HALF_UP);
        return new Capital(tradingProperties.getBot().getMode().name(), capital, botValue, exposure,
            BigDecimal.valueOf(tradingProperties.getTrend().getMaxExposure() * 100).setScale(0, RoundingMode.HALF_UP),
            accountTotal, longTermVolume, longTermValue, price);
    }

    /** 봇 자본 — TrendStrategyService.sleeveAmount 와 같은 정의. LIVE 는 KRW + 봇 포지션 평가액, PAPER 는 KRW. */
    private BigDecimal botCapital(List<Position> open, BigDecimal price, BigDecimal krw) {
        if (krw == null) {
            return null;
        }
        if (!bithumbApiClient.isLive()) {
            return krw.setScale(0, RoundingMode.HALF_UP);
        }
        BigDecimal value = price == null ? BigDecimal.ZERO : open.stream().map(Position::getEntryVolume)
            .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add).multiply(price);
        return krw.add(value).setScale(0, RoundingMode.HALF_UP);
    }

    private Verification verification(String market, DailyRegimeService.TrendSnapshot snap) {
        TradingProperties.Trend config = tradingProperties.getTrend();
        LocalDate start = config.getPaperStartDate();
        // 종료일 = 시작 + N주 (2026-12-27 → 2027-02-21, 이날 판정). 진행 일수는 N×7 일까지 센다
        LocalDate end = start.plusWeeks(config.getPaperWeeks());
        LocalDate today = LocalDate.now(clock);
        long day = Math.max(0, ChronoUnit.DAYS.between(start, today) + 1);
        long total = config.getPaperWeeks() * 7L;

        Set<LocalDate> decided = new TreeSet<>();
        // 저장 시각은 JVM 시간대라 하루 여유를 두고 읽고, 한국 날짜로 바꿔 센다
        for (TradingEvent e : tradingEventService.findByEventTypeSince(DECISION_EVENT, start.minusDays(1).atStartOfDay())) {
            if (e.getCreatedAt() != null) {
                decided.add(ServerTime.kstLocal(e.getCreatedAt()).toLocalDate());
            }
        }
        List<LocalDate> missing = new ArrayList<>();
        // 오늘은 00:05 이후부터 판정 대상 — 시작일 당일은 봇을 켠 시각부터라 포함하되 이벤트가 있으면 통과
        LocalDate lastDue = LocalTime.now(clock).isBefore(DECISION_TIME.plusMinutes(10)) ? today.minusDays(1) : today;
        for (LocalDate d = start; !d.isAfter(lastDue) && !d.isAfter(end); d = d.plusDays(1)) {
            if (!decided.contains(d)) {
                missing.add(d);
            }
        }

        // 체결가 vs 그날 일봉 시가 — 백테스트가 가정한 가격과 실제(모의) 체결의 차이
        BigDecimal gapSum = BigDecimal.ZERO;
        int samples = 0;
        List<Position> all = new ArrayList<>(trendPositions(market, PositionStatus.OPEN));
        all.addAll(trendPositions(market, PositionStatus.CLOSED));
        for (Position p : all) {
            if (p.getOpenedAt() == null || p.getEntryPrice() == null) {
                continue;
            }
            LocalDate d = ServerTime.kstLocal(p.getOpenedAt()).toLocalDate();
            if (d.isBefore(start)) {
                continue;
            }
            DailyBar bar = snap.bars().stream().filter(b -> b.date().equals(d)).findFirst().orElse(null);
            if (bar == null || bar.open() == null || bar.open().signum() == 0) {
                continue;
            }
            gapSum = gapSum.add(pct(p.getEntryPrice(), bar.open()).abs());
            samples++;
        }
        return new Verification(start, end, Math.min(day, total), total, missing, decided.stream()
            .filter(d -> !d.isBefore(start)).toList().size(),
            samples == 0 ? null : gapSum.divide(BigDecimal.valueOf(samples), 3, RoundingMode.HALF_UP), samples);
    }

    private OffsetDateTime nextDecisionAt() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime next = now.toLocalDate().atTime(DECISION_TIME);
        if (!now.isBefore(next)) {
            next = next.plusDays(1);
        }
        return next.atZone(clock.getZone()).toOffsetDateTime();
    }

    private List<Position> trendPositions(String market, PositionStatus status) {
        TradeMode mode = TradeMode.fromName(tradingProperties.getBot().getMode().name());
        return positionRepository.findByMarketAndStatus(market, status).stream()
            .filter(p -> p.getEntrySource() == EntrySource.TREND && mode.includes(p.getMode()))
            .toList();
    }

    private BigDecimal currentPrice() {
        Double p = bithumbApiClient.getCurrentPrice();
        return p == null ? null : BigDecimal.valueOf(p);
    }

    private static BigDecimal balance(BithumbAccountResponse a) {
        if (a == null || a.balance() == null) {
            return null;
        }
        try {
            return new BigDecimal(a.balance());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static BigDecimal pct(BigDecimal value, BigDecimal base) {
        return value.divide(base, 8, RoundingMode.HALF_UP).subtract(BigDecimal.ONE)
            .multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP);
    }
}
