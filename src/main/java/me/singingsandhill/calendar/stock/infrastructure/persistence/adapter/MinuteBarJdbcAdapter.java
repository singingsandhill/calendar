package me.singingsandhill.calendar.stock.infrastructure.persistence.adapter;

import me.singingsandhill.calendar.stock.domain.bar.BarFetchLog;
import me.singingsandhill.calendar.stock.domain.bar.BarFetchStatus;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBar;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarRepository;
import me.singingsandhill.calendar.stock.domain.bar.UniverseDayEntry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;

/**
 * 분봉·유니버스·장부 저장소 (ADR stock/observability/0005).
 *
 * JPA save 를 행마다 부르면 151번 왕복하고 엔티티가 영속성 컨텍스트에 쌓인다. 여기서는 종목·날짜 하나를
 * {@code batchUpdate} 한 번으로 넣는다. Hibernate 전역 배치 설정은 다른 모듈에 영향이 있어 건드리지 않는다.
 * 트랜잭션은 JpaTransactionManager 가 같은 DataSource 커넥션으로 묶는다.
 */
@Repository
public class MinuteBarJdbcAdapter implements MinuteBarRepository {

    private static final String INSERT_BAR =
        "INSERT INTO stock_minute_bar (trade_date, stock_code, minute_idx, open_price, high_price, low_price, close_price, volume) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String MERGE_LOG =
        "MERGE INTO stock_bar_fetch_log (trade_date, stock_code, status, bar_count, attempts, fetched_at) "
            + "KEY (trade_date, stock_code) VALUES (?, ?, ?, ?, ?, ?)";
    private static final String MERGE_UNIVERSE =
        "MERGE INTO stock_universe_day (trade_date, stock_code, source, gap_percent, selected) "
            + "KEY (trade_date, stock_code) VALUES (?, ?, ?, ?, ?)";

    private final JdbcTemplate jdbc;

    public MinuteBarJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void replaceDay(LocalDate tradeDate, String stockCode, List<MinuteBar> bars, BarFetchLog log) {
        jdbc.update("DELETE FROM stock_minute_bar WHERE trade_date = ? AND stock_code = ?",
            Date.valueOf(tradeDate), stockCode);
        if (!bars.isEmpty()) {
            jdbc.batchUpdate(INSERT_BAR, bars, bars.size(), (ps, b) -> {
                ps.setDate(1, Date.valueOf(b.tradeDate()));
                ps.setString(2, b.stockCode());
                ps.setShort(3, (short) b.minuteIdx());
                ps.setInt(4, b.open());
                ps.setInt(5, b.high());
                ps.setInt(6, b.low());
                ps.setInt(7, b.close());
                ps.setLong(8, b.volume());
            });
        }
        saveFetchLog(log);
    }

    @Override
    @Transactional
    public void saveFetchLog(BarFetchLog log) {
        jdbc.update(MERGE_LOG, Date.valueOf(log.tradeDate()), log.stockCode(), log.status().name(),
            (short) log.barCount(), (short) log.attempts(), Timestamp.valueOf(log.fetchedAt()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<BarFetchLog> findFetchLogs(LocalDate from, LocalDate to) {
        return jdbc.query(
            "SELECT trade_date, stock_code, status, bar_count, attempts, fetched_at FROM stock_bar_fetch_log "
                + "WHERE trade_date BETWEEN ? AND ?",
            (rs, i) -> new BarFetchLog(
                rs.getDate(1).toLocalDate(),
                rs.getString(2),
                BarFetchStatus.valueOf(rs.getString(3)),
                rs.getShort(4),
                rs.getShort(5),
                rs.getTimestamp(6).toLocalDateTime()),
            Date.valueOf(from), Date.valueOf(to));
    }

    @Override
    @Transactional(readOnly = true)
    public List<MinuteBar> findByDate(LocalDate tradeDate) {
        return jdbc.query(
            "SELECT trade_date, stock_code, minute_idx, open_price, high_price, low_price, close_price, volume "
                + "FROM stock_minute_bar WHERE trade_date = ? ORDER BY stock_code, minute_idx",
            (rs, i) -> new MinuteBar(
                rs.getDate(1).toLocalDate(),
                rs.getString(2),
                rs.getShort(3),
                rs.getInt(4),
                rs.getInt(5),
                rs.getInt(6),
                rs.getInt(7),
                rs.getLong(8)),
            Date.valueOf(tradeDate));
    }

    @Override
    @Transactional
    public void saveUniverse(List<UniverseDayEntry> entries) {
        if (entries.isEmpty()) {
            return;
        }
        jdbc.batchUpdate(MERGE_UNIVERSE, entries, entries.size(), (ps, e) -> {
            ps.setDate(1, Date.valueOf(e.tradeDate()));
            ps.setString(2, e.stockCode());
            ps.setString(3, e.source());
            ps.setBigDecimal(4, e.gapPercent());
            ps.setBoolean(5, e.selected());
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<UniverseDayEntry> findUniverse(LocalDate tradeDate) {
        return jdbc.query(
            "SELECT trade_date, stock_code, source, gap_percent, selected FROM stock_universe_day "
                + "WHERE trade_date = ? ORDER BY stock_code",
            (rs, i) -> new UniverseDayEntry(
                rs.getDate(1).toLocalDate(),
                rs.getString(2),
                rs.getString(3),
                rs.getBigDecimal(4),
                rs.getBoolean(5)),
            Date.valueOf(tradeDate));
    }

    @Override
    @Transactional
    public int deleteBefore(LocalDate tradeDate) {
        Date cutoff = Date.valueOf(tradeDate);
        int bars = jdbc.update("DELETE FROM stock_minute_bar WHERE trade_date < ?", cutoff);
        jdbc.update("DELETE FROM stock_bar_fetch_log WHERE trade_date < ?", cutoff);
        jdbc.update("DELETE FROM stock_universe_day WHERE trade_date < ?", cutoff);
        return bars;
    }
}
