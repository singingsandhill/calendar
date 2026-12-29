package me.singingsandhill.calendar.stock.infrastructure.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 분봉 테이블 종목코드 칸 6자 → 10자 (ADR stock/observability/0005 §후속).
 *
 * 첫 배포에서 stock_code 를 6자로 만들어 ETN 코드(Q530107, 7자)를 넣다가 백필이 실패했다. ddl-auto update 는
 * 기존 칼럼 길이를 바꾸지 않으므로 기동 시 한 번 넓힌다. 넓히는 경우는 백필이 유니버스 기록 중에 멈춘 직후뿐이라,
 * 그때 남은 유니버스 일부 기록(장부 없는 날)은 지워 다음 백필이 그날을 처음부터 다시 기록하게 한다. 이미 10자면 아무것도 안 한다.
 */
@Component
public class MinuteBarSchemaUpgrade implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MinuteBarSchemaUpgrade.class);
    static final List<String> TABLES = List.of("STOCK_MINUTE_BAR", "STOCK_UNIVERSE_DAY", "STOCK_BAR_FETCH_LOG");
    static final int CODE_LENGTH = 10;

    private final JdbcTemplate jdbc;

    public MinuteBarSchemaUpgrade(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            upgrade();
        } catch (RuntimeException e) {
            log.warn("[MinuteBarSchemaUpgrade] 종목코드 칸 확장 실패 — 백필 전에 확인 필요: {}", e.getMessage());
        }
    }

    /** @return 넓힌 테이블 수 */
    public int upgrade() {
        int widened = 0;
        for (String table : TABLES) {
            List<Integer> len = jdbc.queryForList(
                "SELECT CHARACTER_MAXIMUM_LENGTH FROM INFORMATION_SCHEMA.COLUMNS "
                    + "WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_NAME = ? AND COLUMN_NAME = 'STOCK_CODE'",
                Integer.class, table);
            if (len.isEmpty() || len.get(0) == null || len.get(0) >= CODE_LENGTH) {
                continue;
            }
            jdbc.execute("ALTER TABLE " + table + " ALTER COLUMN stock_code SET DATA TYPE VARCHAR(" + CODE_LENGTH + ")");
            widened++;
            log.info("[MinuteBarSchemaUpgrade] {}.stock_code VARCHAR({}) → VARCHAR({})", table, len.get(0), CODE_LENGTH);
        }
        if (widened > 0) {
            int removed = jdbc.update("DELETE FROM stock_universe_day u WHERE NOT EXISTS "
                + "(SELECT 1 FROM stock_bar_fetch_log l WHERE l.trade_date = u.trade_date)");
            log.info("[MinuteBarSchemaUpgrade] 장부 없는 유니버스 기록 {}행 삭제 — 다음 백필이 다시 기록", removed);
        }
        return widened;
    }
}
