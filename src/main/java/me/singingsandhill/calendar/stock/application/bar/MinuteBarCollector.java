package me.singingsandhill.calendar.stock.application.bar;

import me.singingsandhill.calendar.stock.domain.bar.BarFetchLog;
import me.singingsandhill.calendar.stock.domain.bar.BarFetchStatus;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBar;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarRepository;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarWindow;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisMinuteBar;
import me.singingsandhill.calendar.stock.infrastructure.config.StockBarProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 종목·날짜 단위 1분봉 수집 (ADR stock/observability/0005).
 *
 * 중복 방지: (1) 장부가 COMPLETE·NO_DATA 거나 시도 한도를 다 쓴 종목·날짜는 API 를 부르지 않는다,
 * (2) 응답 안에서 분 번호로 합쳐 겹치는 분을 하나로, (3) 저장은 종목·날짜 단위 삭제→배치 삽입→장부 갱신 한 트랜잭션.
 */
@Service
public class MinuteBarCollector {

    private static final Logger log = LoggerFactory.getLogger(MinuteBarCollector.class);

    /** 첫 호출 시각 — 11:30 부터 거꾸로 120분(09:31~11:30). */
    static final String FIRST_CALL_HOUR = "113000";
    /** 한 호출의 최대 행 수 — 이보다 적게 오면 장 시작부터 다 받은 것. */
    static final int MAX_ROWS_PER_CALL = 120;

    private static final DateTimeFormatter HHMMSS = DateTimeFormatter.ofPattern("HHmmss");

    private final KoreaInvestmentApiClient api;
    private final MinuteBarRepository repository;
    private final StockBarProperties properties;
    private final Clock clock;

    public MinuteBarCollector(KoreaInvestmentApiClient api,
                              MinuteBarRepository repository,
                              StockBarProperties properties,
                              Clock clock) {
        this.api = api;
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /** 한 종목·날짜를 받은 결과. bars 는 분 번호 오름차순, 중복 없음. */
    public record FetchOutcome(BarFetchStatus status, List<MinuteBar> bars, int calls) {}

    /** 한 날짜 수집 결과 집계. */
    public record CollectSummary(int complete, int partial, int failed, int noData, int skipped, int calls, int rows) {
        public static CollectSummary empty() {
            return new CollectSummary(0, 0, 0, 0, 0, 0, 0);
        }

        public CollectSummary plus(CollectSummary o) {
            return new CollectSummary(complete + o.complete, partial + o.partial, failed + o.failed,
                noData + o.noData, skipped + o.skipped, calls + o.calls, rows + o.rows);
        }
    }

    /**
     * 한 날짜의 종목들을 수집한다. 장부 기준으로 이미 끝난 종목은 건너뛰므로 몇 번을 다시 돌려도 안전하다.
     */
    public CollectSummary collect(LocalDate date, List<String> codes, ApiPacer pacer) {
        Map<String, BarFetchLog> logs = new HashMap<>();
        for (BarFetchLog l : repository.findFetchLogs(date, date)) {
            logs.put(l.stockCode(), l);
        }
        int complete = 0, partial = 0, failed = 0, noData = 0, skipped = 0, calls = 0, rows = 0;
        for (String code : codes) {
            BarFetchLog previous = logs.get(code);
            if (previous != null && previous.isSettled(properties.getMaxAttempts())) {
                skipped++;
                continue;
            }
            int attempts = (previous != null ? previous.attempts() : 0) + 1;
            FetchOutcome outcome;
            try {
                outcome = fetchDay(code, date, pacer);
            } catch (Exception e) {
                log.warn("[{}] {} 분봉 수집 예외: {}", code, date, e.getMessage());
                outcome = new FetchOutcome(BarFetchStatus.FAILED, List.of(), 0);
            }
            calls += outcome.calls();
            BarFetchLog entry = new BarFetchLog(date, code, outcome.status(), outcome.bars().size(), attempts,
                LocalDateTime.now(clock));
            try {
                if (outcome.bars().isEmpty()) {
                    repository.saveFetchLog(entry);
                } else {
                    repository.replaceDay(date, code, outcome.bars(), entry);
                    rows += outcome.bars().size();
                }
            } catch (Exception e) {
                log.error("[{}] {} 분봉 저장 실패: {}", code, date, e.getMessage());
                outcome = new FetchOutcome(BarFetchStatus.FAILED, List.of(), outcome.calls());
            }
            switch (outcome.status()) {
                case COMPLETE -> complete++;
                case PARTIAL -> partial++;
                case FAILED -> failed++;
                case NO_DATA -> noData++;
            }
        }
        return new CollectSummary(complete, partial, failed, noData, skipped, calls, rows);
    }

    /**
     * 한 종목·날짜의 09:00~11:30 분봉. 11:30 기준 120분을 먼저 받고, 장 시작 쪽이 남았으면 한 번 더 부른다.
     */
    public FetchOutcome fetchDay(String code, LocalDate date, ApiPacer pacer) {
        pacer.pace();
        List<KisMinuteBar> first = api.getMinuteBarsOfDay(code, date, FIRST_CALL_HOUR);
        if (first == null) {
            return new FetchOutcome(BarFetchStatus.FAILED, List.of(), 1);
        }
        String yyyymmdd = date.format(DateTimeFormatter.BASIC_ISO_DATE);
        List<KisMinuteBar> sameDay = first.stream().filter(b -> yyyymmdd.equals(b.date())).toList();

        LocalTime earliest = sameDay.stream()
            .map(b -> parseTime(b.time()))
            .filter(t -> t != null)
            .min(LocalTime::compareTo)
            .orElse(null);

        List<KisMinuteBar> all = new ArrayList<>(sameDay);
        int calls = 1;
        boolean needEarlier = sameDay.isEmpty()
            || (first.size() >= MAX_ROWS_PER_CALL && earliest != null && earliest.isAfter(MinuteBarWindow.START));
        if (needEarlier) {
            String hour = sameDay.isEmpty() ? "093000" : earliest.minusMinutes(1).format(HHMMSS);
            pacer.pace();
            List<KisMinuteBar> second = api.getMinuteBarsOfDay(code, date, hour);
            calls++;
            if (second == null) {
                List<MinuteBar> bars = toBars(code, date, all);
                return new FetchOutcome(bars.isEmpty() ? BarFetchStatus.FAILED : BarFetchStatus.PARTIAL, bars, calls);
            }
            second.stream().filter(b -> yyyymmdd.equals(b.date())).forEach(all::add);
        }
        List<MinuteBar> bars = toBars(code, date, all);
        return new FetchOutcome(bars.isEmpty() ? BarFetchStatus.NO_DATA : BarFetchStatus.COMPLETE, bars, calls);
    }

    static List<MinuteBar> toBars(String code, LocalDate date, List<KisMinuteBar> raw) {
        List<MinuteBar> bars = new ArrayList<>(raw.size());
        for (KisMinuteBar r : raw) {
            int idx = MinuteBarWindow.indexOf(parseTime(r.time()));
            if (idx < 0 || r.close() <= 0) {
                continue;
            }
            int open = r.open() > 0 ? r.open() : r.close();
            int high = Math.max(r.high(), Math.max(open, r.close()));
            int low = r.low() > 0 ? Math.min(r.low(), Math.min(open, r.close())) : Math.min(open, r.close());
            bars.add(new MinuteBar(date, code, idx, open, high, low, r.close(), Math.max(0, r.volume())));
        }
        return MinuteBarWindow.merge(bars);
    }

    private static LocalTime parseTime(String hhmmss) {
        if (hhmmss == null || hhmmss.length() < 4) {
            return null;
        }
        try {
            String s = hhmmss.length() >= 6 ? hhmmss.substring(0, 6) : hhmmss + "00";
            return LocalTime.parse(s, HHMMSS);
        } catch (Exception e) {
            return null;
        }
    }
}
