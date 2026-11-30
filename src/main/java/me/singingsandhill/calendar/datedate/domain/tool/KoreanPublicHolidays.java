package me.singingsandhill.calendar.datedate.domain.tool;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * 2025~2027년 대한민국 관공서 공휴일·대체공휴일(평일 한정) 단일 진실원 (ADR datedate/domain/0015).
 *
 * <p>출처: 관공서의 공휴일에 관한 규정·우주항공청 월력요항(천문연 데이터) 및
 * 2026년 제헌절 공휴일 재지정 개정안. 주식 거래소 고유 휴장(노동절 5/1·연말 휴장 12/31)은
 * 일반 영업일 계산과 구분되므로 제외한다. 2028년분은 2027년 말 월력요항 발표 후 추가한다.
 */
public final class KoreanPublicHolidays {

    public static final int MIN_YEAR = 2025;
    public static final int MAX_YEAR = 2027;

    private static final List<LocalDate> WEEKDAY_HOLIDAYS = List.of(
            // === 2025 (17일) ===
            LocalDate.of(2025, 1, 1),   // 신정
            LocalDate.of(2025, 1, 27),  // 설날 임시공휴일
            LocalDate.of(2025, 1, 28),  // 설날 연휴
            LocalDate.of(2025, 1, 29),  // 설날
            LocalDate.of(2025, 1, 30),  // 설날 연휴
            LocalDate.of(2025, 3, 3),   // 삼일절 대체공휴일
            LocalDate.of(2025, 5, 5),   // 어린이날·부처님오신날
            LocalDate.of(2025, 5, 6),   // 어린이날·부처님오신날 대체공휴일
            LocalDate.of(2025, 6, 3),   // 제21대 대통령 선거일
            LocalDate.of(2025, 6, 6),   // 현충일
            LocalDate.of(2025, 8, 15),  // 광복절
            LocalDate.of(2025, 10, 3),  // 개천절
            LocalDate.of(2025, 10, 6),  // 추석
            LocalDate.of(2025, 10, 7),  // 추석 연휴
            LocalDate.of(2025, 10, 8),  // 추석 대체공휴일
            LocalDate.of(2025, 10, 9),  // 한글날
            LocalDate.of(2025, 12, 25), // 성탄절
            // === 2026 (15일) ===
            LocalDate.of(2026, 1, 1),   // 신정
            LocalDate.of(2026, 2, 16),  // 설날 연휴
            LocalDate.of(2026, 2, 17),  // 설날
            LocalDate.of(2026, 2, 18),  // 설날 연휴
            LocalDate.of(2026, 3, 2),   // 삼일절 대체공휴일
            LocalDate.of(2026, 5, 5),   // 어린이날
            LocalDate.of(2026, 5, 25),  // 부처님오신날 대체공휴일
            LocalDate.of(2026, 6, 3),   // 제9회 전국동시지방선거일
            LocalDate.of(2026, 7, 17),  // 제헌절 (2026 공휴일 재지정)
            LocalDate.of(2026, 8, 17),  // 광복절 대체공휴일
            LocalDate.of(2026, 9, 24),  // 추석 연휴
            LocalDate.of(2026, 9, 25),  // 추석
            LocalDate.of(2026, 10, 5),  // 개천절 대체공휴일
            LocalDate.of(2026, 10, 9),  // 한글날
            LocalDate.of(2026, 12, 25), // 성탄절
            // === 2027 (14일) ===
            LocalDate.of(2027, 1, 1),   // 신정
            LocalDate.of(2027, 2, 8),   // 설날 연휴
            LocalDate.of(2027, 2, 9),   // 설날 대체공휴일
            LocalDate.of(2027, 3, 1),   // 삼일절
            LocalDate.of(2027, 5, 5),   // 어린이날
            LocalDate.of(2027, 5, 13),  // 부처님오신날
            LocalDate.of(2027, 7, 19),  // 제헌절 대체공휴일
            LocalDate.of(2027, 8, 16),  // 광복절 대체공휴일
            LocalDate.of(2027, 9, 14),  // 추석 연휴
            LocalDate.of(2027, 9, 15),  // 추석
            LocalDate.of(2027, 9, 16),  // 추석 연휴
            LocalDate.of(2027, 10, 4),  // 개천절 대체공휴일
            LocalDate.of(2027, 10, 11), // 한글날 대체공휴일
            LocalDate.of(2027, 12, 27)  // 성탄절 대체공휴일
    );

    private static final Set<LocalDate> HOLIDAY_SET = Set.copyOf(WEEKDAY_HOLIDAYS);

    private static final List<String> ISO_DATES = WEEKDAY_HOLIDAYS.stream()
            .map(LocalDate::toString)
            .toList();

    private KoreanPublicHolidays() {
    }

    public static List<LocalDate> all() {
        return WEEKDAY_HOLIDAYS;
    }

    public static List<String> isoDates() {
        return ISO_DATES;
    }

    public static boolean isHoliday(LocalDate date) {
        return date != null && HOLIDAY_SET.contains(date);
    }

    /**
     * 시작일 포함, 종료일 미포함 구간의 영업일 수를 계산한다(화면 JS {@code countWorkingDays} 와 동일 규약).
     */
    public static int countWorkingDays(LocalDate startInclusive, LocalDate endExclusive, boolean excludeKoreanHolidays) {
        if (startInclusive == null || endExclusive == null || !startInclusive.isBefore(endExclusive)) {
            return 0;
        }
        int count = 0;
        for (LocalDate cur = startInclusive; cur.isBefore(endExclusive); cur = cur.plusDays(1)) {
            DayOfWeek dow = cur.getDayOfWeek();
            if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
                continue;
            }
            if (excludeKoreanHolidays && HOLIDAY_SET.contains(cur)) {
                continue;
            }
            count++;
        }
        return count;
    }

    /**
     * 시작일 포함, 종료일 미포함 구간 안에 포함된 평일 관공서 공휴일 수를 반환한다.
     */
    public static int countHolidaysInRange(LocalDate startInclusive, LocalDate endExclusive) {
        if (startInclusive == null || endExclusive == null || !startInclusive.isBefore(endExclusive)) {
            return 0;
        }
        int count = 0;
        for (LocalDate cur = startInclusive; cur.isBefore(endExclusive); cur = cur.plusDays(1)) {
            if (HOLIDAY_SET.contains(cur)) {
                count++;
            }
        }
        return count;
    }
}
