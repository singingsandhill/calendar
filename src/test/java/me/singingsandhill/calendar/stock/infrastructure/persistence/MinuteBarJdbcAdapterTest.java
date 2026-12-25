package me.singingsandhill.calendar.stock.infrastructure.persistence;

import me.singingsandhill.calendar.stock.domain.bar.BarFetchLog;
import me.singingsandhill.calendar.stock.domain.bar.BarFetchStatus;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBar;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarRepository;
import me.singingsandhill.calendar.stock.domain.bar.UniverseDayEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 실제 스키마(ddl-auto 로 엔티티에서 생성)에 JdbcTemplate SQL 이 맞는지, 교체 저장이 중복 없이 원자적인지 확인
 * (ADR stock/observability/0005).
 */
@SpringBootTest
@ActiveProfiles("test")
class MinuteBarJdbcAdapterTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 23);
    private static final LocalDateTime AT = LocalDateTime.of(2026, 12, 23, 15, 40);

    @Autowired
    private MinuteBarRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM stock_minute_bar");
        jdbc.update("DELETE FROM stock_bar_fetch_log");
        jdbc.update("DELETE FROM stock_universe_day");
    }

    private static List<MinuteBar> bars(String code, int from, int to, int price) {
        List<MinuteBar> list = new ArrayList<>();
        for (int i = from; i <= to; i++) {
            list.add(new MinuteBar(DAY, code, i, price, price + 5, price - 5, price + 1, 100L + i));
        }
        return list;
    }

    private int barCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM stock_minute_bar", Integer.class);
    }

    @Test
    @DisplayName("같은 종목·날짜를 다시 저장하면 행이 늘지 않고 새 값으로 바뀐다")
    void replaceDayIsIdempotent() {
        repository.replaceDay(DAY, "005930", bars("005930", 0, 150, 1000),
            new BarFetchLog(DAY, "005930", BarFetchStatus.PARTIAL, 151, 1, AT));
        repository.replaceDay(DAY, "005930", bars("005930", 0, 150, 2000),
            new BarFetchLog(DAY, "005930", BarFetchStatus.COMPLETE, 151, 2, AT));

        assertThat(barCount()).isEqualTo(151);
        List<MinuteBar> read = repository.findByDate(DAY);
        assertThat(read).hasSize(151);
        assertThat(read.get(0).open()).isEqualTo(2000);
        assertThat(repository.findFetchLogs(DAY, DAY)).singleElement().satisfies(l -> {
            assertThat(l.status()).isEqualTo(BarFetchStatus.COMPLETE);
            assertThat(l.attempts()).isEqualTo(2);
        });
    }

    @Test
    @DisplayName("저장 중 실패하면 삭제까지 되돌아가 기존 분봉이 그대로 남는다")
    void failedReplaceRollsBack() {
        repository.replaceDay(DAY, "005930", bars("005930", 0, 9, 1000),
            new BarFetchLog(DAY, "005930", BarFetchStatus.COMPLETE, 10, 1, AT));

        List<MinuteBar> duplicated = new ArrayList<>(bars("005930", 0, 4, 3000));
        duplicated.add(duplicated.get(0)); // 같은 분 두 번 → 기본키 위반
        assertThatThrownBy(() -> repository.replaceDay(DAY, "005930", duplicated,
            new BarFetchLog(DAY, "005930", BarFetchStatus.COMPLETE, 6, 2, AT)))
            .isInstanceOf(RuntimeException.class);

        assertThat(barCount()).isEqualTo(10);
        assertThat(repository.findByDate(DAY).get(0).open()).isEqualTo(1000);
    }

    @Test
    @DisplayName("날짜 조회는 종목·분 순서, 유니버스는 MERGE, 보관 기간 삭제는 세 테이블 모두")
    void readOrderMergeAndRetention() {
        repository.replaceDay(DAY, "B", bars("B", 5, 6, 10), new BarFetchLog(DAY, "B", BarFetchStatus.COMPLETE, 2, 1, AT));
        repository.replaceDay(DAY, "A", bars("A", 0, 1, 10), new BarFetchLog(DAY, "A", BarFetchStatus.COMPLETE, 2, 1, AT));
        assertThat(repository.findByDate(DAY)).extracting(b -> b.stockCode() + b.minuteIdx())
            .containsExactly("A0", "A1", "B5", "B6");

        repository.saveUniverse(List.of(new UniverseDayEntry(DAY, "A", "FALLBACK", new BigDecimal("0.30"), false)));
        repository.saveUniverse(List.of(new UniverseDayEntry(DAY, "A", "FALLBACK", new BigDecimal("1.25"), true)));
        assertThat(repository.findUniverse(DAY)).singleElement().satisfies(e -> {
            assertThat(e.gapPercent()).isEqualByComparingTo("1.25");
            assertThat(e.selected()).isTrue();
        });

        assertThat(repository.deleteBefore(DAY.plusDays(1))).isEqualTo(4);
        assertThat(repository.findFetchLogs(DAY, DAY)).isEmpty();
        assertThat(repository.findUniverse(DAY)).isEmpty();
    }
}
