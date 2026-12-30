package me.singingsandhill.calendar.stock.replay;



import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 리플레이 러너가 운영 H2 사본 스키마(분봉·유니버스·포지션·종목)를 읽고 보고서를 쓰는지 (ADR stock/observability/0005).
 */
class StockReplayRunnerSmokeTest {

    @TempDir
    Path dir;

    @Test
    @DisplayName("application.yaml 의 stock.* 가 바인딩된다")
    void bindsYaml() throws Exception {
        assertThat(StockReplayRunnerTest.loadProperties().getEntry().getBounceThresholdPercent()).isNotNull();
    }

    @Test
    @DisplayName("H2 사본으로 리플레이를 돌려 보고서와 CSV 를 쓰고, PAPER 진입과 대조한다")
    void runsAgainstH2Copy() throws Exception {
        Path db = dir.resolve("stockdb");
        try (Connection c = DriverManager.getConnection("jdbc:h2:file:" + db, "sa", "");
             Statement st = c.createStatement()) {
            st.execute("CREATE TABLE stock_minute_bar (trade_date DATE, stock_code VARCHAR(10), minute_idx SMALLINT, "
                + "open_price INT, high_price INT, low_price INT, close_price INT, volume BIGINT)");
            st.execute("CREATE TABLE stock_universe_day (trade_date DATE, stock_code VARCHAR(10), source VARCHAR(10), "
                + "gap_percent DECIMAL(7,2), selected BOOLEAN)");
            st.execute("CREATE TABLE stock_monitoring (stock_code VARCHAR(10), product_type VARCHAR(10))");
            st.execute("CREATE TABLE stock_positions (trading_date DATE, stock_code VARCHAR(10), entered_at TIMESTAMP, "
                + "close_reason VARCHAR(30), mode VARCHAR(10))");
            int[] path = new int[151];
            for (int m = 0; m <= 150; m++) {
                path[m] = m < 10 ? 10000 : m < 19 ? 10200 : m < 21 ? 10300 : m < 22 ? 10140 : m < 25 ? 10100 : m < 30 ? 10160 : 9950;
            }
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO stock_minute_bar VALUES ('2026-12-23','005930',?,?,?,?,?,1000)")) {
                for (int m = 0; m <= 150; m++) {
                    ps.setInt(1, m);
                    for (int k = 2; k <= 5; k++) {
                        ps.setInt(k, path[m]);
                    }
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            st.execute("INSERT INTO stock_universe_day VALUES ('2026-12-23','005930','SCREENED',1.20,TRUE)");
            st.execute("INSERT INTO stock_monitoring VALUES ('005930','STOCK')");
            // 서버는 UTC 로 저장: 00:26 = 09:26 KST
            st.execute("INSERT INTO stock_positions VALUES ('2026-12-23','005930','2026-12-23 00:26:10','STOP_LOSS','PAPER')");
        }

        Path out = dir.resolve("out");
        System.setProperty("replay.db", db + ".mv.db");
        System.setProperty("replay.from", "2026-12-01");
        System.setProperty("replay.to", "2026-12-24");
        System.setProperty("replay.out", out.toString());
        try {
            new StockReplayRunnerTest().replay();
        } finally {
            for (String k : List.of("replay.db", "replay.from", "replay.to", "replay.out")) {
                System.clearProperty(k);
            }
        }

        try (var files = Files.list(out)) {
            List<Path> list = files.toList();
            assertThat(list).hasSize(4);
            String md = Files.readString(list.stream().filter(p -> p.toString().endsWith(".md")).findFirst().orElseThrow());
            assertThat(md).contains("PAPER 진입 1건 중 리플레이 일치(±2분) 1건 (100%), 일치 건 청산 사유 같음 1건 (100%)");
        }
    }
}
