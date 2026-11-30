package me.singingsandhill.calendar.datedate.domain.tool;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class KoreanPublicHolidaysTest {

    @Test
    @DisplayName("2025~2027년 관공서 공휴일 46일이 모두 평일(월~금)이며 오름차순·중복 없음이다")
    void allEntriesAreSortedUniqueWeekdays() {
        List<LocalDate> holidays = KoreanPublicHolidays.all();

        assertThat(holidays).hasSize(46);
        assertThat(holidays).doesNotHaveDuplicates();
        assertThat(holidays).isSorted();
        assertThat(holidays).allSatisfy(date -> {
            assertThat(date.getYear()).isBetween(2025, 2027);
            assertThat(date.getDayOfWeek())
                    .as("%s 는 주말이 아니어야 한다", date)
                    .isNotIn(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        });
        assertThat(KoreanPublicHolidays.isoDates()).hasSameSizeAs(holidays);
    }

    @Test
    @DisplayName("KRX 고유 휴장(노동절·연말 휴장)은 포함하지 않고 관공서 공휴일·대체공휴일만 포함한다")
    void excludesKrxOnlyClosures() {
        assertThat(KoreanPublicHolidays.isHoliday(LocalDate.of(2026, 5, 1))).isFalse();   // 노동절
        assertThat(KoreanPublicHolidays.isHoliday(LocalDate.of(2026, 12, 31))).isFalse(); // 연말 휴장
        assertThat(KoreanPublicHolidays.isHoliday(LocalDate.of(2027, 5, 3))).isFalse();   // 노동절 대체공휴일
        assertThat(KoreanPublicHolidays.isHoliday(LocalDate.of(2026, 7, 17))).isTrue();   // 제헌절
        assertThat(KoreanPublicHolidays.isHoliday(LocalDate.of(2027, 7, 19))).isTrue();   // 제헌절 대체공휴일
    }

    @Test
    @DisplayName("2026 설날·추석 주간 영업일 계산 — 공휴일 제외 시 정확히 차감된다")
    void countWorkingDaysAcrossMajorHolidays() {
        // 2026 설날 주간: 2026-02-16(월)~18(수) 3일 공휴일 → 7일 중 평일 5일, 공휴일 제외 시 2일
        LocalDate seollalStart = LocalDate.of(2026, 2, 16);
        LocalDate seollalEnd = LocalDate.of(2026, 2, 23);
        assertThat(KoreanPublicHolidays.countWorkingDays(seollalStart, seollalEnd, false)).isEqualTo(5);
        assertThat(KoreanPublicHolidays.countWorkingDays(seollalStart, seollalEnd, true)).isEqualTo(2);
        assertThat(KoreanPublicHolidays.countHolidaysInRange(seollalStart, seollalEnd)).isEqualTo(3);

        // 2026 추석 주간: 2026-09-24(목)~25(금) 2일 공휴일 → 7일 중 평일 5일, 공휴일 제외 시 3일
        LocalDate chuseokStart = LocalDate.of(2026, 9, 21);
        LocalDate chuseokEnd = LocalDate.of(2026, 9, 28);
        assertThat(KoreanPublicHolidays.countWorkingDays(chuseokStart, chuseokEnd, false)).isEqualTo(5);
        assertThat(KoreanPublicHolidays.countWorkingDays(chuseokStart, chuseokEnd, true)).isEqualTo(3);
        assertThat(KoreanPublicHolidays.countHolidaysInRange(chuseokStart, chuseokEnd)).isEqualTo(2);
    }
}
