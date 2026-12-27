package me.singingsandhill.calendar.datedate.domain.tool;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class KoreanPublicHolidaysTest {

    @Test
    @DisplayName("2025~2027년 관공서 공휴일 48일이 모두 평일(월~금)이며 오름차순·중복 없음이다")
    void allEntriesAreSortedUniqueWeekdays() {
        List<LocalDate> holidays = KoreanPublicHolidays.all();

        assertThat(holidays).hasSize(48);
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
    @DisplayName("KRX 고유 휴장(연말 휴장)은 포함하지 않고, 2026년부터 공휴일인 노동절·제헌절과 그 대체공휴일은 포함한다")
    void excludesKrxOnlyClosures() {
        assertThat(KoreanPublicHolidays.isHoliday(LocalDate.of(2025, 5, 1))).isFalse();   // 노동절 (공휴일 지정 전)
        assertThat(KoreanPublicHolidays.isHoliday(LocalDate.of(2026, 5, 1))).isTrue();    // 노동절
        assertThat(KoreanPublicHolidays.isHoliday(LocalDate.of(2026, 12, 31))).isFalse(); // 연말 휴장
        assertThat(KoreanPublicHolidays.isHoliday(LocalDate.of(2027, 5, 3))).isTrue();    // 노동절 대체공휴일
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

        // 노동절: 2026-05-01(금), 2027-05-03(월, 대체) → 5월 영업일은 두 해 모두 18일
        for (int year : new int[] {2026, 2027}) {
            assertThat(KoreanPublicHolidays.countWorkingDays(LocalDate.of(year, 5, 1), LocalDate.of(year, 6, 1), true))
                    .as("%d년 5월 영업일", year)
                    .isEqualTo(18);
        }
    }

    @Test
    @DisplayName("연도별 공휴일 메타데이터(한/영 이름 포함)는 2025=17일, 2026=16일, 2027=15일이다")
    void entriesForYearHaveCompleteBilingualMetadata() {
        assertThat(KoreanPublicHolidays.entriesForYear(2025)).hasSize(17);
        assertThat(KoreanPublicHolidays.entriesForYear(2026)).hasSize(16);
        assertThat(KoreanPublicHolidays.entriesForYear(2027)).hasSize(15);
        assertThat(KoreanPublicHolidays.allEntries()).allSatisfy(entry -> {
            assertThat(entry.nameKo()).isNotBlank();
            assertThat(entry.nameEn()).isNotBlank();
        });
    }

    @Test
    @DisplayName("2026·2027 황금연휴 및 징검다리 연차 조합을 정확히 산출한다")
    void goldenBreaksComputeExactLongWeekendsAndBridgeLeaves() {
        var breaks2026 = KoreanPublicHolidays.goldenBreaksForYear(2026);
        // 2026 신정(목) + 1/2(금) 연차 1일 → 4일 연휴 (1/1~1/4)
        assertThat(breaks2026).anySatisfy(b -> {
            assertThat(b.startDate()).isEqualTo(LocalDate.of(2026, 1, 1));
            assertThat(b.endDate()).isEqualTo(LocalDate.of(2026, 1, 4));
            assertThat(b.totalDays()).isEqualTo(4);
            assertThat(b.leaveDays()).isEqualTo(1);
            assertThat(b.recommendedLeaveDates()).containsExactly(LocalDate.of(2026, 1, 2));
        });
        // 2026 설날: 자연 5일(2/14~2/18) + 연차 2일(2/19~20) 시 9일(2/14~2/22)
        assertThat(breaks2026).anySatisfy(b -> {
            assertThat(b.startDate()).isEqualTo(LocalDate.of(2026, 2, 14));
            assertThat(b.endDate()).isEqualTo(LocalDate.of(2026, 2, 18));
            assertThat(b.totalDays()).isEqualTo(5);
            assertThat(b.leaveDays()).isEqualTo(0);
        });
        assertThat(breaks2026).anySatisfy(b -> {
            assertThat(b.startDate()).isEqualTo(LocalDate.of(2026, 2, 14));
            assertThat(b.endDate()).isEqualTo(LocalDate.of(2026, 2, 22));
            assertThat(b.totalDays()).isEqualTo(9);
            assertThat(b.leaveDays()).isEqualTo(2);
            assertThat(b.recommendedLeaveDates()).containsExactly(LocalDate.of(2026, 2, 19), LocalDate.of(2026, 2, 20));
        });
        // 2026 노동절(금)·어린이날(화) + 5/4(월) 연차 1일 → 5일 연휴 (5/1~5/5)
        assertThat(breaks2026).anySatisfy(b -> {
            assertThat(b.startDate()).isEqualTo(LocalDate.of(2026, 5, 1));
            assertThat(b.endDate()).isEqualTo(LocalDate.of(2026, 5, 5));
            assertThat(b.totalDays()).isEqualTo(5);
            assertThat(b.leaveDays()).isEqualTo(1);
            assertThat(b.recommendedLeaveDates()).containsExactly(LocalDate.of(2026, 5, 4));
        });
        // 2026 제헌절(금): 자연 3일 연휴 (7/17~7/19)
        assertThat(breaks2026).anySatisfy(b -> {
            assertThat(b.startDate()).isEqualTo(LocalDate.of(2026, 7, 17));
            assertThat(b.endDate()).isEqualTo(LocalDate.of(2026, 7, 19));
            assertThat(b.totalDays()).isEqualTo(3);
            assertThat(b.leaveDays()).isEqualTo(0);
        });

        var breaks2027 = KoreanPublicHolidays.goldenBreaksForYear(2027);
        // 2027 노동절 대체공휴일(월 5/3)·어린이날(수) + 5/4(화) 연차 1일 → 5일 연휴 (5/1~5/5)
        assertThat(breaks2027).anySatisfy(b -> {
            assertThat(b.startDate()).isEqualTo(LocalDate.of(2027, 5, 1));
            assertThat(b.endDate()).isEqualTo(LocalDate.of(2027, 5, 5));
            assertThat(b.totalDays()).isEqualTo(5);
            assertThat(b.leaveDays()).isEqualTo(1);
            assertThat(b.recommendedLeaveDates()).containsExactly(LocalDate.of(2027, 5, 4));
        });
        // 2027 부처님오신날(목 5/13) + 5/14(금) 연차 1일 → 4일 연휴 (5/13~5/16)
        assertThat(breaks2027).anySatisfy(b -> {
            assertThat(b.startDate()).isEqualTo(LocalDate.of(2027, 5, 13));
            assertThat(b.endDate()).isEqualTo(LocalDate.of(2027, 5, 16));
            assertThat(b.totalDays()).isEqualTo(4);
            assertThat(b.leaveDays()).isEqualTo(1);
        });
        // 2027 추석(화~목 9/14~16) + 9/13(월)·9/17(금) 연차 2일 → 9일 황금연휴 (9/11~9/19)
        assertThat(breaks2027).anySatisfy(b -> {
            assertThat(b.startDate()).isEqualTo(LocalDate.of(2027, 9, 11));
            assertThat(b.endDate()).isEqualTo(LocalDate.of(2027, 9, 19));
            assertThat(b.totalDays()).isEqualTo(9);
            assertThat(b.leaveDays()).isEqualTo(2);
            assertThat(b.recommendedLeaveDates()).containsExactly(LocalDate.of(2027, 9, 13), LocalDate.of(2027, 9, 17));
        });
    }
}
