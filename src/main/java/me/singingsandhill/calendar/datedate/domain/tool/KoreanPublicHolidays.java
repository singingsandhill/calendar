package me.singingsandhill.calendar.datedate.domain.tool;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 2025~2027년 대한민국 관공서 공휴일·대체공휴일(평일 한정) 단일 진실원 (ADR datedate/domain/0015).
 *
 * <p>출처: 관공서의 공휴일에 관한 규정·우주항공청 월력요항(천문연 데이터) 및
 * 2026년 노동절·제헌절 공휴일 지정 개정(노동절은 2026년부터 공휴일·대체공휴일 대상이라 2025-05-01 은 없음).
 * 주식 거래소 고유 휴장(연말 휴장 12/31)은 일반 영업일 계산과 구분되므로 제외한다. 2028년분은 2027년 말 월력요항 발표 후 추가한다.
 */
public final class KoreanPublicHolidays {

    public static final int MIN_YEAR = 2025;
    public static final int MAX_YEAR = 2027;

    /** 단일 평일 관공서 공휴일 메타데이터. */
    public record HolidayEntry(LocalDate date, String nameKo, String nameEn, boolean substitute) {
    }

    /** 연휴(자연 3일+ 또는 징검다리 연차 1~2일 조합) 계산 결과. */
    public record GoldenBreak(
            LocalDate startDate,
            LocalDate endDate,
            int totalDays,
            int leaveDays,
            List<LocalDate> recommendedLeaveDates,
            String labelKo,
            String labelEn
    ) {
    }

    private static final List<HolidayEntry> ENTRIES = List.of(
            // === 2025 (17일) ===
            new HolidayEntry(LocalDate.of(2025, 1, 1),   "신정",                  "New Year's Day",                false),
            new HolidayEntry(LocalDate.of(2025, 1, 27),  "설날 임시공휴일",        "Lunar New Year (Temporary)",    false),
            new HolidayEntry(LocalDate.of(2025, 1, 28),  "설날 연휴",              "Lunar New Year Holiday",        false),
            new HolidayEntry(LocalDate.of(2025, 1, 29),  "설날",                  "Lunar New Year",                false),
            new HolidayEntry(LocalDate.of(2025, 1, 30),  "설날 연휴",              "Lunar New Year Holiday",        false),
            new HolidayEntry(LocalDate.of(2025, 3, 3),   "삼일절 대체공휴일",      "Independence Movement Day (Sub)", true),
            new HolidayEntry(LocalDate.of(2025, 5, 5),   "어린이날·부처님오신날",  "Children's Day & Buddha's Bday", false),
            new HolidayEntry(LocalDate.of(2025, 5, 6),   "어린이날 대체공휴일",    "Children's Day (Sub)",          true),
            new HolidayEntry(LocalDate.of(2025, 6, 3),   "제21대 대통령 선거일",   "Presidential Election Day",     false),
            new HolidayEntry(LocalDate.of(2025, 6, 6),   "현충일",                "Memorial Day",                  false),
            new HolidayEntry(LocalDate.of(2025, 8, 15),  "광복절",                "Liberation Day",                false),
            new HolidayEntry(LocalDate.of(2025, 10, 3),  "개천절",                "National Foundation Day",       false),
            new HolidayEntry(LocalDate.of(2025, 10, 6),  "추석",                  "Chuseok",                       false),
            new HolidayEntry(LocalDate.of(2025, 10, 7),  "추석 연휴",             "Chuseok Holiday",               false),
            new HolidayEntry(LocalDate.of(2025, 10, 8),  "추석 대체공휴일",        "Chuseok (Sub)",                 true),
            new HolidayEntry(LocalDate.of(2025, 10, 9),  "한글날",                "Hangeul Day",                   false),
            new HolidayEntry(LocalDate.of(2025, 12, 25), "성탄절",                "Christmas Day",                 false),
            // === 2026 (16일) ===
            new HolidayEntry(LocalDate.of(2026, 1, 1),   "신정",                  "New Year's Day",                false),
            new HolidayEntry(LocalDate.of(2026, 2, 16),  "설날 연휴",             "Lunar New Year Holiday",        false),
            new HolidayEntry(LocalDate.of(2026, 2, 17),  "설날",                  "Lunar New Year",                false),
            new HolidayEntry(LocalDate.of(2026, 2, 18),  "설날 연휴",             "Lunar New Year Holiday",        false),
            new HolidayEntry(LocalDate.of(2026, 3, 2),   "삼일절 대체공휴일",      "Independence Movement Day (Sub)", true),
            new HolidayEntry(LocalDate.of(2026, 5, 1),   "노동절",                "Labor Day",                     false),
            new HolidayEntry(LocalDate.of(2026, 5, 5),   "어린이날",              "Children's Day",                false),
            new HolidayEntry(LocalDate.of(2026, 5, 25),  "부처님오신날 대체공휴일", "Buddha's Birthday (Sub)",       true),
            new HolidayEntry(LocalDate.of(2026, 6, 3),   "제9회 지방선거일",       "Local Election Day",            false),
            new HolidayEntry(LocalDate.of(2026, 7, 17),  "제헌절",                "Constitution Day",              false),
            new HolidayEntry(LocalDate.of(2026, 8, 17),  "광복절 대체공휴일",      "Liberation Day (Sub)",          true),
            new HolidayEntry(LocalDate.of(2026, 9, 24),  "추석 연휴",             "Chuseok Holiday",               false),
            new HolidayEntry(LocalDate.of(2026, 9, 25),  "추석",                  "Chuseok",                       false),
            new HolidayEntry(LocalDate.of(2026, 10, 5),  "개천절 대체공휴일",      "National Foundation Day (Sub)", true),
            new HolidayEntry(LocalDate.of(2026, 10, 9),  "한글날",                "Hangeul Day",                   false),
            new HolidayEntry(LocalDate.of(2026, 12, 25), "성탄절",                "Christmas Day",                 false),
            // === 2027 (15일) ===
            new HolidayEntry(LocalDate.of(2027, 1, 1),   "신정",                  "New Year's Day",                false),
            new HolidayEntry(LocalDate.of(2027, 2, 8),   "설날 연휴",             "Lunar New Year Holiday",        false),
            new HolidayEntry(LocalDate.of(2027, 2, 9),   "설날 대체공휴일",        "Lunar New Year (Sub)",          true),
            new HolidayEntry(LocalDate.of(2027, 3, 1),   "삼일절",                "Independence Movement Day",     false),
            new HolidayEntry(LocalDate.of(2027, 5, 3),   "노동절 대체공휴일",      "Labor Day (Sub)",               true),
            new HolidayEntry(LocalDate.of(2027, 5, 5),   "어린이날",              "Children's Day",                false),
            new HolidayEntry(LocalDate.of(2027, 5, 13),  "부처님오신날",          "Buddha's Birthday",             false),
            new HolidayEntry(LocalDate.of(2027, 7, 19),  "제헌절 대체공휴일",      "Constitution Day (Sub)",        true),
            new HolidayEntry(LocalDate.of(2027, 8, 16),  "광복절 대체공휴일",      "Liberation Day (Sub)",          true),
            new HolidayEntry(LocalDate.of(2027, 9, 14),  "추석 연휴",             "Chuseok Holiday",               false),
            new HolidayEntry(LocalDate.of(2027, 9, 15),  "추석",                  "Chuseok",                       false),
            new HolidayEntry(LocalDate.of(2027, 9, 16),  "추석 연휴",             "Chuseok Holiday",               false),
            new HolidayEntry(LocalDate.of(2027, 10, 4),  "개천절 대체공휴일",      "National Foundation Day (Sub)", true),
            new HolidayEntry(LocalDate.of(2027, 10, 11), "한글날 대체공휴일",      "Hangeul Day (Sub)",             true),
            new HolidayEntry(LocalDate.of(2027, 12, 27), "성탄절 대체공휴일",      "Christmas Day (Sub)",           true)
    );

    private static final List<LocalDate> WEEKDAY_HOLIDAYS = ENTRIES.stream()
            .map(HolidayEntry::date)
            .toList();

    private static final Map<LocalDate, HolidayEntry> ENTRY_MAP = ENTRIES.stream()
            .collect(Collectors.toUnmodifiableMap(HolidayEntry::date, e -> e));

    private static final Set<LocalDate> HOLIDAY_SET = ENTRY_MAP.keySet();

    private static final List<String> ISO_DATES = WEEKDAY_HOLIDAYS.stream()
            .map(LocalDate::toString)
            .toList();

    private KoreanPublicHolidays() {
    }

    public static List<LocalDate> all() {
        return WEEKDAY_HOLIDAYS;
    }

    public static List<HolidayEntry> allEntries() {
        return ENTRIES;
    }

    public static List<HolidayEntry> entriesForYear(int year) {
        return ENTRIES.stream()
                .filter(e -> e.date().getYear() == year)
                .toList();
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

    /**
     * 해당 연도의 공휴일 기반 연휴(자연 3일 이상) 및 징검다리 연차 추천(연차 1일→4일+, 연차 2일→5일+)을 계산한다.
     * 주말(토·일)과 평일 공휴일 SSOT만으로 산출해 요일·연휴 일수 오기재를 원천 차단한다.
     */
    public static List<GoldenBreak> goldenBreaksForYear(int year) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            return List.of();
        }
        LocalDate scanStart = LocalDate.of(year - 1, 12, 27);
        LocalDate scanEnd = LocalDate.of(year + 1, 1, 5);

        List<OffBlock> blocks = new ArrayList<>();
        LocalDate cur = scanStart;
        while (!cur.isAfter(scanEnd)) {
            if (isOffDay(cur)) {
                LocalDate bStart = cur;
                List<HolidayEntry> included = new ArrayList<>();
                while (!cur.isAfter(scanEnd) && isOffDay(cur)) {
                    HolidayEntry entry = ENTRY_MAP.get(cur);
                    if (entry != null) {
                        included.add(entry);
                    }
                    cur = cur.plusDays(1);
                }
                blocks.add(new OffBlock(bStart, cur.minusDays(1), included));
            } else {
                cur = cur.plusDays(1);
            }
        }

        Map<String, GoldenBreak> dedup = new LinkedHashMap<>();
        for (int i = 0; i < blocks.size(); i++) {
            OffBlock block = blocks.get(i);
            if (!hasHolidayInYear(block, year)) {
                continue;
            }

            // 1) 자연 연휴 (연차 0일, 3일 이상)
            int naturalDays = inclusiveDays(block.start(), block.end());
            if (naturalDays >= 3) {
                addBreak(dedup, block.start(), block.end(), List.of(), block.holidays());
            }

            // 2) 왼쪽 징검다리 (연차 1~2일로 이전 휴일 블록과 연결)
            List<LocalDate> leftBridge = i > 0 ? weekdaysBetween(blocks.get(i - 1).end(), block.start()) : List.of();
            if (!leftBridge.isEmpty() && leftBridge.size() <= 2) {
                OffBlock prev = blocks.get(i - 1);
                int total = inclusiveDays(prev.start(), block.end());
                if ((leftBridge.size() == 1 && total >= 4) || (leftBridge.size() == 2 && total >= 5)) {
                    addBreak(dedup, prev.start(), block.end(), leftBridge, mergeHolidays(prev, block));
                }
            }

            // 3) 오른쪽 징검다리 (연차 1~2일로 다음 휴일 블록과 연결)
            List<LocalDate> rightBridge = i + 1 < blocks.size()
                    ? weekdaysBetween(block.end(), blocks.get(i + 1).start())
                    : List.of();
            if (!rightBridge.isEmpty() && rightBridge.size() <= 2) {
                OffBlock next = blocks.get(i + 1);
                int total = inclusiveDays(block.start(), next.end());
                if ((rightBridge.size() == 1 && total >= 4) || (rightBridge.size() == 2 && total >= 5)) {
                    addBreak(dedup, block.start(), next.end(), rightBridge, mergeHolidays(block, next));
                }
            }

            // 4) 양쪽 1일씩 연차 2일로 앞·뒤 주말 모두 연결 (예: 2027 추석 화~목 + 월·금 = 9일)
            if (leftBridge.size() == 1 && rightBridge.size() == 1) {
                OffBlock prev = blocks.get(i - 1);
                OffBlock next = blocks.get(i + 1);
                List<LocalDate> bothLeaves = List.of(leftBridge.get(0), rightBridge.get(0));
                int total = inclusiveDays(prev.start(), next.end());
                if (total >= 6) {
                    List<HolidayEntry> merged = new ArrayList<>();
                    merged.addAll(prev.holidays());
                    merged.addAll(block.holidays());
                    merged.addAll(next.holidays());
                    addBreak(dedup, prev.start(), next.end(), bothLeaves, merged);
                }
            }
        }

        return dedup.values().stream()
                .sorted(Comparator.comparing(GoldenBreak::startDate).thenComparingInt(GoldenBreak::leaveDays))
                .toList();
    }

    private record OffBlock(LocalDate start, LocalDate end, List<HolidayEntry> holidays) {
    }

    private static boolean isOffDay(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY || HOLIDAY_SET.contains(date);
    }

    private static boolean hasHolidayInYear(OffBlock block, int year) {
        return block.holidays().stream().anyMatch(h -> h.date().getYear() == year);
    }

    private static int inclusiveDays(LocalDate start, LocalDate end) {
        return (int) ChronoUnit.DAYS.between(start, end) + 1;
    }

    private static List<LocalDate> weekdaysBetween(LocalDate prevEnd, LocalDate nextStart) {
        List<LocalDate> gap = new ArrayList<>();
        for (LocalDate d = prevEnd.plusDays(1); d.isBefore(nextStart); d = d.plusDays(1)) {
            gap.add(d);
        }
        return gap;
    }

    private static List<HolidayEntry> mergeHolidays(OffBlock a, OffBlock b) {
        List<HolidayEntry> merged = new ArrayList<>(a.holidays().size() + b.holidays().size());
        merged.addAll(a.holidays());
        merged.addAll(b.holidays());
        return merged;
    }

    private static void addBreak(
            Map<String, GoldenBreak> dedup,
            LocalDate start,
            LocalDate end,
            List<LocalDate> leaves,
            List<HolidayEntry> holidays
    ) {
        String key = start + "_" + end;
        if (dedup.containsKey(key)) {
            return;
        }
        String labelKo = holidays.stream()
                .map(HolidayEntry::nameKo)
                .map(KoreanPublicHolidays::simplifyKoLabel)
                .distinct()
                .collect(Collectors.joining(" · "));
        String labelEn = holidays.stream()
                .map(HolidayEntry::nameEn)
                .map(KoreanPublicHolidays::simplifyEnLabel)
                .distinct()
                .collect(Collectors.joining(" & "));
        dedup.put(key, new GoldenBreak(
                start,
                end,
                inclusiveDays(start, end),
                leaves.size(),
                List.copyOf(leaves),
                labelKo,
                labelEn
        ));
    }

    private static String simplifyKoLabel(String raw) {
        if (raw.startsWith("설날")) return "설날 연휴";
        if (raw.startsWith("추석")) return "추석 연휴";
        return raw.replace(" 대체공휴일", "");
    }

    private static String simplifyEnLabel(String raw) {
        if (raw.startsWith("Lunar New Year")) return "Lunar New Year";
        if (raw.startsWith("Chuseok")) return "Chuseok";
        return raw.replace(" (Sub)", "");
    }
}
