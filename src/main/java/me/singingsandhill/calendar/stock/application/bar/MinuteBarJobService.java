package me.singingsandhill.calendar.stock.application.bar;

import me.singingsandhill.calendar.stock.application.observability.TradeEvents;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarRepository;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.config.StockBarProperties;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 분봉 수집 작업 — 매일 장 마감 후 수집과 관리자 백필 (ADR stock/observability/0005).
 *
 * 두 작업은 같은 잠금을 쓴다: 이미 돌고 있으면 나중 요청은 바로 거절된다. 장중(08:00~15:35)에는 백필을 받지 않아
 * 매매 루프와 KIS 호출 한도를 나눠 쓰지 않는다. 수집은 장부 기준으로 멱등이라 중간에 멈춰도 다시 돌리면 이어서 받는다.
 */
@Service
public class MinuteBarJobService {

    private static final Logger log = LoggerFactory.getLogger(MinuteBarJobService.class);

    static final LocalTime MARKET_GUARD_START = LocalTime.of(8, 0);
    static final LocalTime MARKET_GUARD_END = LocalTime.of(15, 35);
    /** KIS 분봉 보관 한도(약 1년). */
    static final int MAX_BACKFILL_DAYS = 365;

    public enum Mode { DAILY, BACKFILL }

    /** 진행 상황 — 관리자 API 응답. */
    public record JobStatus(
        boolean running,
        Mode mode,
        LocalDate from,
        LocalDate to,
        LocalDate currentDate,
        int daysDone,
        int daysTotal,
        MinuteBarCollector.CollectSummary summary,
        LocalDateTime startedAt,
        LocalDateTime finishedAt,
        String message
    ) {
        static JobStatus idle() {
            return new JobStatus(false, null, null, null, null, 0, 0,
                MinuteBarCollector.CollectSummary.empty(), null, null, "대기");
        }
    }

    private final MinuteBarCollector collector;
    private final UniverseDayRecorder recorder;
    private final MinuteBarRepository repository;
    private final KoreaInvestmentApiClient api;
    private final StockProperties stockProperties;
    private final StockBarProperties barProperties;
    private final Clock clock;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile JobStatus status = JobStatus.idle();

    public MinuteBarJobService(MinuteBarCollector collector,
                               UniverseDayRecorder recorder,
                               MinuteBarRepository repository,
                               KoreaInvestmentApiClient api,
                               StockProperties stockProperties,
                               StockBarProperties barProperties,
                               Clock clock) {
        this.collector = collector;
        this.recorder = recorder;
        this.repository = repository;
        this.api = api;
        this.stockProperties = stockProperties;
        this.barProperties = barProperties;
        this.clock = clock;
    }

    public JobStatus getStatus() {
        return status;
    }

    /**
     * 매일 15:40 — 오늘과 직전 catchUpDays 거래일을 수집하고 보관 기간이 지난 행을 지운다. 동기 실행.
     */
    public JobStatus runDaily() {
        if (!barProperties.isEnabled() || !api.isConfigured()) {
            return status;
        }
        LocalDate today = LocalDate.now(clock);
        List<LocalDate> days = previousTradingDays(today, barProperties.getCatchUpDays());
        days.add(today);
        if (!running.compareAndSet(false, true)) {
            log.warn("분봉 수집이 이미 실행 중 — 매일 수집 건너뜀");
            return status;
        }
        try {
            process(Mode.DAILY, days);
            if (barProperties.getRetentionDays() > 0) {
                int deleted = repository.deleteBefore(today.minusDays(barProperties.getRetentionDays()));
                if (deleted > 0) {
                    log.info("보관 기간 초과 분봉 {}행 삭제", deleted);
                }
            }
        } finally {
            running.set(false);
        }
        return status;
    }

    /**
     * 백필 시작 — 검증 후 별도 스레드에서 돈다. 거절 사유가 있으면 IllegalStateException/IllegalArgumentException.
     */
    public JobStatus startBackfill(LocalDate from, LocalDate to) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        if (!api.isConfigured()) {
            throw new IllegalStateException("KIS API 가 설정되지 않았습니다");
        }
        if (from == null || to == null || from.isAfter(to)) {
            throw new IllegalArgumentException("from <= to 여야 합니다");
        }
        if (to.isAfter(today) || (to.equals(today) && now.toLocalTime().isBefore(MARKET_GUARD_END))) {
            throw new IllegalArgumentException("to 는 어제까지(오늘은 15:35 이후) 가능합니다");
        }
        if (from.isBefore(today.minusDays(MAX_BACKFILL_DAYS))) {
            throw new IllegalArgumentException("KIS 분봉 보관 한도(1년)보다 이전입니다");
        }
        if (inMarketGuard(now)) {
            throw new IllegalStateException("장중(08:00~15:35)에는 백필을 실행하지 않습니다");
        }
        List<LocalDate> days = tradingDaysBetween(from, to);
        if (days.isEmpty()) {
            throw new IllegalArgumentException("기간에 거래일이 없습니다");
        }
        if (!running.compareAndSet(false, true)) {
            throw new IllegalStateException("분봉 수집이 이미 실행 중입니다");
        }
        Thread worker = new Thread(() -> {
            try {
                process(Mode.BACKFILL, days);
            } catch (Exception e) {
                log.error("분봉 백필 실패: {}", e.getMessage(), e);
                status = withMessage(status, false, "실패: " + e.getMessage());
            } finally {
                running.set(false);
            }
        }, "stock-bar-backfill");
        worker.setDaemon(true);
        status = new JobStatus(true, Mode.BACKFILL, from, to, null, 0, days.size(),
            MinuteBarCollector.CollectSummary.empty(), now, null, "시작");
        worker.start();
        return status;
    }

    private void process(Mode mode, List<LocalDate> days) {
        LocalDateTime startedAt = LocalDateTime.now(clock);
        ApiPacer pacer = new ApiPacer(barProperties.getMinCallIntervalMs());
        status = new JobStatus(true, mode, days.get(0), days.get(days.size() - 1), null, 0, days.size(),
            MinuteBarCollector.CollectSummary.empty(), startedAt, null, "유니버스 기록 중");

        int universeDays = recorder.recordMissing(days, pacer);

        MinuteBarCollector.CollectSummary total = MinuteBarCollector.CollectSummary.empty();
        int done = 0;
        String message = "완료";
        for (LocalDate day : days) {
            if (mode == Mode.BACKFILL && inMarketGuard(LocalDateTime.now(clock))) {
                message = "중단: 장 시작 시각 — 다시 실행하면 이어서 받습니다";
                break;
            }
            status = new JobStatus(true, mode, days.get(0), days.get(days.size() - 1), day, done, days.size(),
                total, startedAt, null, "수집 중");
            total = total.plus(collector.collect(day, recorder.targetsFor(day), pacer));
            done++;
        }
        LocalDateTime finishedAt = LocalDateTime.now(clock);
        status = new JobStatus(false, mode, days.get(0), days.get(days.size() - 1), null, done, days.size(),
            total, startedAt, finishedAt, message);
        TradeEvents.event("BARS_COLLECTED")
            .with("mode", mode)
            .with("days", done)
            .with("universeDays", universeDays)
            .with("complete", total.complete())
            .with("partial", total.partial())
            .with("failed", total.failed())
            .with("noData", total.noData())
            .with("skipped", total.skipped())
            .with("calls", total.calls())
            .with("rows", total.rows())
            .with("seconds", java.time.Duration.between(startedAt, finishedAt).toSeconds())
            .log();
    }

    private JobStatus withMessage(JobStatus s, boolean isRunning, String message) {
        return new JobStatus(isRunning, s.mode(), s.from(), s.to(), s.currentDate(), s.daysDone(), s.daysTotal(),
            s.summary(), s.startedAt(), LocalDateTime.now(clock), message);
    }

    boolean inMarketGuard(LocalDateTime now) {
        if (!isTradingDay(now.toLocalDate())) {
            return false;
        }
        LocalTime t = now.toLocalTime();
        return !t.isBefore(MARKET_GUARD_START) && t.isBefore(MARKET_GUARD_END);
    }

    public boolean isTradingDay(LocalDate d) {
        DayOfWeek w = d.getDayOfWeek();
        return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY && !stockProperties.getTrading().isHoliday(d);
    }

    List<LocalDate> tradingDaysBetween(LocalDate from, LocalDate to) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (isTradingDay(d)) {
                days.add(d);
            }
        }
        return days;
    }

    List<LocalDate> previousTradingDays(LocalDate today, int count) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = today.minusDays(1); days.size() < count && d.isAfter(today.minusDays(count * 3L + 10)); d = d.minusDays(1)) {
            if (isTradingDay(d)) {
                days.add(0, d);
            }
        }
        return days;
    }
}
