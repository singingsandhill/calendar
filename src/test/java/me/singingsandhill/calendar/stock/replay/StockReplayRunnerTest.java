package me.singingsandhill.calendar.stock.replay;

import me.singingsandhill.calendar.stock.application.replay.StockReplayEngine;
import me.singingsandhill.calendar.stock.application.replay.StockReplayConfig;
import me.singingsandhill.calendar.stock.application.replay.ReplayReport;

import me.singingsandhill.calendar.stock.domain.bar.MinuteBar;
import me.singingsandhill.calendar.stock.domain.bar.UniverseDayEntry;
import me.singingsandhill.calendar.stock.domain.stock.StockProductType;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 주식 분봉 리플레이 실행 진입점 (ADR stock/observability/0005) — 기본 test 에서 제외(@Tag replay).
 * <pre>./gradlew replay --tests '*StockReplayRunnerTest*' -Dreplay.db=&lt;운영 H2 사본(.mv.db)&gt; [-Dreplay.from=2026-09-01] [-Dreplay.to=2026-12-24] [-Dreplay.paper-cash=1000000] [-Dreplay.db-hours=9]</pre>
 * 운영 DB 에는 접속하지 않는다(사본을 읽기 전용으로 연다). 설정은 application.yaml 의 stock.* 를 그대로 바인딩.
 * 출력: build/replay/stock-replay-&lt;오늘&gt;.md (요약·PAPER 대조) 와 설정별 거래 CSV.
 */
@Tag("replay")
class StockReplayRunnerTest {

    @Test
    void replay() throws Exception {
        String dbPath = System.getProperty("replay.db");
        assumeTrue(dbPath != null, "replay.db 미지정 — ./gradlew replay -Dreplay.db=<H2 사본 경로>");
        LocalDate from = LocalDate.parse(System.getProperty("replay.from", "2025-12-26"));
        LocalDate to = LocalDate.parse(System.getProperty("replay.to", LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(1).toString()));
        Path out = Path.of(System.getProperty("replay.out", "build/replay"));

        StockReplayConfig base = StockReplayConfig.from("A 현행(선정 종목)", loadProperties());
        String cash = System.getProperty("replay.paper-cash");
        if (cash != null) {
            base = base.withPaperCash(new BigDecimal(cash));
        }
        List<StockReplayConfig> configs = List.of(
            base,
            base.withName("A 현행(갭 1~10% 전체)").withUniverse(false, BigDecimal.ONE, BigDecimal.TEN),
            base.withName("A 손절 한도 없음").withDailyStopLimit(0));

        String url = "jdbc:h2:file:" + Path.of(dbPath).toAbsolutePath().toString().replaceFirst("\\.mv\\.db$", "")
            + ";ACCESS_MODE_DATA=r;IFEXISTS=TRUE";
        try (Connection c = DriverManager.getConnection(url,
                System.getProperty("replay.db-user", "sa"), System.getProperty("replay.db-password", ""))) {
            List<LocalDate> days = days(c, from, to);
            assumeTrue(!days.isEmpty(), "분봉 없음 (" + from + " ~ " + to + ") — 먼저 /api/stock/bars/backfill");
            Map<String, StockProductType> types = productTypes(c);

            StringBuilder md = new StringBuilder("# 주식 분봉 리플레이 " + from + " ~ " + to + "\n\n")
                .append("DB: ").append(Path.of(dbPath).getFileName()).append(", 분봉 있는 거래일 ").append(days.size()).append("일\n\n")
                .append(ReplayReport.markdownHeader()).append('\n');
            Map<String, List<StockReplayEngine.ReplayTrade>> results = new LinkedHashMap<>();
            for (StockReplayConfig cfg : configs) {
                List<StockReplayEngine.ReplayTrade> all = new ArrayList<>();
                for (LocalDate d : days) {
                    all.addAll(StockReplayEngine.runDay(new StockReplayEngine.DayInput(d, bars(c, d), universe(c, d), types), cfg));
                }
                results.put(cfg.name(), all);
                md.append(ReplayReport.of(cfg.name(), all, days).markdownRow()).append('\n');
            }

            md.append("\n## PAPER 대조 (").append(base.name()).append(")\n\n")
                .append(parity(results.get(base.name()), paperPositions(c, days), dbHours(c)));

            Files.createDirectories(out);
            String stamp = LocalDate.now(ZoneId.of("Asia/Seoul")).toString();
            Path report = out.resolve("stock-replay-" + stamp + ".md");
            Files.writeString(report, md.toString());
            int i = 0;
            for (Map.Entry<String, List<StockReplayEngine.ReplayTrade>> e : results.entrySet()) {
                Files.writeString(out.resolve("stock-replay-" + stamp + "-" + (char) ('a' + i++) + ".csv"), csv(e.getValue()));
            }
            System.out.println("[replay] wrote " + report.toAbsolutePath());
            System.out.println(md);
        }
    }

    static StockProperties loadProperties() throws Exception {
        StandardEnvironment env = new StandardEnvironment();
        for (PropertySource<?> ps : new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yaml"))) {
            env.getPropertySources().addLast(ps);
        }
        return Binder.get(env).bind("stock", StockProperties.class).orElseGet(StockProperties::new);
    }

    private static List<LocalDate> days(Connection c, LocalDate from, LocalDate to) throws Exception {
        List<LocalDate> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT DISTINCT trade_date FROM stock_minute_bar WHERE trade_date BETWEEN ? AND ? ORDER BY trade_date")) {
            ps.setObject(1, from);
            ps.setObject(2, to);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getObject(1, LocalDate.class));
                }
            }
        }
        return out;
    }

    private static List<MinuteBar> bars(Connection c, LocalDate d) throws Exception {
        List<MinuteBar> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT stock_code, minute_idx, open_price, high_price, low_price, "
                + "close_price, volume FROM stock_minute_bar WHERE trade_date = ? ORDER BY stock_code, minute_idx")) {
            ps.setObject(1, d);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new MinuteBar(d, rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5),
                        rs.getInt(6), rs.getLong(7)));
                }
            }
        }
        return out;
    }

    private static List<UniverseDayEntry> universe(Connection c, LocalDate d) throws Exception {
        List<UniverseDayEntry> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT stock_code, source, gap_percent, selected FROM stock_universe_day WHERE trade_date = ?")) {
            ps.setObject(1, d);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new UniverseDayEntry(d, rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBoolean(4)));
                }
            }
        }
        return out;
    }

    private static Map<String, StockProductType> productTypes(Connection c) throws Exception {
        Map<String, StockProductType> out = new HashMap<>();
        try (ResultSet rs = c.createStatement().executeQuery(
                "SELECT stock_code, MAX(product_type) FROM stock_monitoring WHERE product_type IS NOT NULL GROUP BY stock_code")) {
            while (rs.next()) {
                try {
                    out.put(rs.getString(1), StockProductType.valueOf(rs.getString(2)));
                } catch (IllegalArgumentException ignored) {
                    // 알 수 없는 값은 주식으로 취급
                }
            }
        }
        return out;
    }

    record PaperPosition(LocalDate date, String code, LocalDateTime enteredAt, String closeReason) {}

    private static List<PaperPosition> paperPositions(Connection c, List<LocalDate> days) throws Exception {
        List<PaperPosition> out = new ArrayList<>();
        if (days.isEmpty()) {
            return out;
        }
        try (PreparedStatement ps = c.prepareStatement("SELECT trading_date, stock_code, entered_at, close_reason "
                + "FROM stock_positions WHERE trading_date BETWEEN ? AND ? AND (mode = 'PAPER' OR mode IS NULL)")) {
            ps.setObject(1, days.get(0));
            ps.setObject(2, days.get(days.size() - 1));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Timestamp at = rs.getTimestamp(3);
                    out.add(new PaperPosition(rs.getObject(1, LocalDate.class), rs.getString(2),
                        at == null ? null : at.toLocalDateTime(), rs.getString(4)));
                }
            }
        }
        out.removeIf(p -> !days.contains(p.date()));
        return out;
    }

    /** DB 시각 − KST (시간). 서버가 UTC 로 저장하면 −9. -Dreplay.db-hours 로 덮어쓴다. */
    private static long dbHours(Connection c) {
        String v = System.getProperty("replay.db-hours");
        return v != null ? Long.parseLong(v) : -9;
    }

    /** 운영 PAPER 진입과 리플레이 진입을 종목·날짜·±2분으로 짝짓고, 짝마다 청산 사유가 같은지 본다. */
    static String parity(List<StockReplayEngine.ReplayTrade> replay, List<PaperPosition> paper, long dbHours) {
        int matched = 0, sameReason = 0;
        StringBuilder rows = new StringBuilder("| 날짜 | 종목 | PAPER 진입 | 리플레이 진입 | PAPER 사유 | 리플레이 사유 |\n|---|---|---|---|---|---|\n");
        List<StockReplayEngine.ReplayTrade> pool = new ArrayList<>(replay);
        for (PaperPosition p : paper) {
            LocalTime paperTime = p.enteredAt() == null ? null : p.enteredAt().minusHours(dbHours).toLocalTime();
            StockReplayEngine.ReplayTrade hit = null;
            for (StockReplayEngine.ReplayTrade t : pool) {
                if (t.date().equals(p.date()) && t.stockCode().equals(p.code()) && paperTime != null
                        && Math.abs(ChronoUnit.MINUTES.between(paperTime, t.entryTime())) <= 2) {
                    hit = t;
                    break;
                }
            }
            if (hit != null) {
                pool.remove(hit);
                matched++;
                if (String.valueOf(hit.closeReason()).equals(p.closeReason())) {
                    sameReason++;
                }
            }
            rows.append(String.format("| %s | %s | %s | %s | %s | %s |%n", p.date(), p.code(), paperTime,
                hit == null ? "-" : hit.entryTime(), p.closeReason(), hit == null ? "-" : hit.closeReason()));
        }
        return String.format("PAPER 진입 %d건 중 리플레이 일치(±2분) %d건 (%s), 일치 건 청산 사유 같음 %d건 (%s). 목표: 진입 70%%·사유 80%%. "
                + "리플레이에만 있는 진입 %d건.%n%n",
            paper.size(), matched, pct(matched, paper.size()), sameReason, pct(sameReason, matched), pool.size()) + rows;
    }

    private static String pct(int a, int b) {
        return b == 0 ? "-" : Math.round(a * 100.0 / b) + "%";
    }

    private static String csv(List<StockReplayEngine.ReplayTrade> trades) {
        StringBuilder sb = new StringBuilder("date,code,entry_time,entry_price,qty,exit_time,close_reason,pnl,pnl_pct,mfe_pct,mae_pct\n");
        for (StockReplayEngine.ReplayTrade t : trades) {
            sb.append(String.join(",", t.date().toString(), t.stockCode(), t.entryTime().toString(),
                t.entryPrice().toPlainString(), String.valueOf(t.quantity()), t.exitTime().toString(),
                String.valueOf(t.closeReason()), t.realizedPnl().toPlainString(), t.realizedPnlPercent().toPlainString(),
                String.valueOf(t.mfePercent()), String.valueOf(t.maePercent()))).append('\n');
        }
        return sb.toString();
    }
}
