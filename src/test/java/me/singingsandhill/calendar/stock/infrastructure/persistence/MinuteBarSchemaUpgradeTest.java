package me.singingsandhill.calendar.stock.infrastructure.persistence;

import me.singingsandhill.calendar.stock.infrastructure.config.MinuteBarSchemaUpgrade;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 6자로 만들어진 운영 테이블을 기동 시 10자로 넓히고, 장부 없는 유니버스 일부 기록을 지우는지 (ADR stock/observability/0005).
 */
class MinuteBarSchemaUpgradeTest {

    @Test
    @DisplayName("stock_code VARCHAR(6) → 10, 7자 ETN 코드 저장 가능, 장부 없는 유니버스 행 삭제, 두 번째 실행은 무변화")
    void widensAndCleans() {
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:upgrade;DB_CLOSE_DELAY=-1", "sa", ""));
        jdbc.execute("CREATE TABLE stock_minute_bar (trade_date DATE NOT NULL, stock_code VARCHAR(6) NOT NULL, minute_idx SMALLINT NOT NULL, "
            + "open_price INT, PRIMARY KEY (trade_date, stock_code, minute_idx))");
        jdbc.execute("CREATE TABLE stock_universe_day (trade_date DATE NOT NULL, stock_code VARCHAR(6) NOT NULL, source VARCHAR(10), "
            + "PRIMARY KEY (trade_date, stock_code))");
        jdbc.execute("CREATE TABLE stock_bar_fetch_log (trade_date DATE NOT NULL, stock_code VARCHAR(6) NOT NULL, status VARCHAR(10), "
            + "PRIMARY KEY (trade_date, stock_code))");
        jdbc.update("INSERT INTO stock_universe_day VALUES ('2025-12-29', '005930', 'RANK')");
        jdbc.update("INSERT INTO stock_universe_day VALUES ('2025-12-30', '005930', 'RANK')");
        jdbc.update("INSERT INTO stock_bar_fetch_log VALUES ('2025-12-29', '005930', 'COMPLETE')");

        MinuteBarSchemaUpgrade upgrade = new MinuteBarSchemaUpgrade(jdbc);
        assertThat(upgrade.upgrade()).isEqualTo(3);

        jdbc.update("INSERT INTO stock_universe_day VALUES ('2025-12-29', 'Q530107', 'RANK')");
        jdbc.update("INSERT INTO stock_minute_bar VALUES ('2025-12-29', 'Q530107', 0, 100)");
        assertThat(jdbc.queryForList("SELECT trade_date FROM stock_universe_day WHERE stock_code = '005930'", String.class))
            .containsExactly("2025-12-29");
        assertThat(upgrade.upgrade()).isZero();
    }
}
