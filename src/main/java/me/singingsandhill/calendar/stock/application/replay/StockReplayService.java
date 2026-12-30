package me.singingsandhill.calendar.stock.application.replay;

import me.singingsandhill.calendar.common.application.stats.TradeStats;
import me.singingsandhill.calendar.common.presentation.time.ServerTime;
import me.singingsandhill.calendar.stock.domain.bar.BarFetchLog;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBar;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarRepository;
import me.singingsandhill.calendar.stock.domain.bar.UniverseDayEntry;
import me.singingsandhill.calendar.stock.domain.stock.Stock;
import me.singingsandhill.calendar.stock.domain.stock.StockProductType;
import me.singingsandhill.calendar.stock.domain.stock.StockRepository;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 운영 DB 의 분봉으로 지금 설정의 매매 규칙을 다시 돌린다 — 대시보드 "리플레이 겹쳐 보기" (ADR stock/observability/0006).
 *
 * 엔진은 ADR stock/observability/0005 의 순수 함수 그대로다(테스트 러너와 같은 코드). 하루씩 읽고 버려 메모리를 붙잡지 않으며,
 * 동시에 한 번만 돈다. 분봉 장부에 기록이 있는 날만 돌리므로 수집 전 기간은 빈 결과다.
 */
@Service
public class StockReplayService {

    public static final int MAX_DAYS = 180;

    private final MinuteBarRepository minuteBarRepository;
    private final StockRepository stockRepository;
    private final StockProperties stockProperties;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public StockReplayService(MinuteBarRepository minuteBarRepository, StockRepository stockRepository,
                              StockProperties stockProperties) {
        this.minuteBarRepository = minuteBarRepository;
        this.stockRepository = stockRepository;
        this.stockProperties = stockProperties;
    }

    public record Result(LocalDate from, LocalDate to, String config, List<LocalDate> days, ReplayReport report,
                         TradeStats.Summary stats, List<StockReplayEngine.ReplayTrade> trades) {}

    /**
     * @throws IllegalArgumentException 기간이 잘못됐거나 {@link #MAX_DAYS} 초과
     * @throws IllegalStateException    다른 리플레이가 도는 중
     */
    public Result replay(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to) || from.plusDays(MAX_DAYS).isBefore(to)) {
            throw new IllegalArgumentException("기간은 " + MAX_DAYS + "일 이내여야 합니다");
        }
        if (!running.compareAndSet(false, true)) {
            throw new IllegalStateException("리플레이가 이미 실행 중입니다");
        }
        try {
            StockReplayConfig config = StockReplayConfig.from("현행 설정", stockProperties);
            TreeSet<LocalDate> days = new TreeSet<>();
            for (BarFetchLog log : minuteBarRepository.findFetchLogs(from, to)) {
                days.add(log.tradeDate());
            }
            List<StockReplayEngine.ReplayTrade> trades = new ArrayList<>();
            List<LocalDate> ran = new ArrayList<>();
            for (LocalDate d : days) {
                List<MinuteBar> bars = minuteBarRepository.findByDate(d);
                if (bars.isEmpty()) {
                    continue;
                }
                List<UniverseDayEntry> universe = minuteBarRepository.findUniverse(d);
                Map<String, StockProductType> types = new HashMap<>();
                for (Stock s : stockRepository.findByTradingDate(d)) {
                    if (s.getProductType() != null) {
                        types.put(s.getStockCode(), s.getProductType());
                    }
                }
                trades.addAll(StockReplayEngine.runDay(new StockReplayEngine.DayInput(d, bars, universe, types), config));
                ran.add(d);
            }
            TradeStats.Summary stats = TradeStats.of(trades.stream()
                .filter(t -> t.exitTime() != null)
                .map(t -> new TradeStats.ClosedTrade(t.date().atTime(t.exitTime()).atZone(ServerTime.KST).toOffsetDateTime(),
                    t.realizedPnl(), t.realizedPnlPercent(), null))
                .toList());
            return new Result(from, to, config.name(), ran, ReplayReport.of(config.name(), trades, ran), stats, trades);
        } finally {
            running.set(false);
        }
    }
}
