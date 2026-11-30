package me.singingsandhill.calendar.datedate.domain.usecase;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import me.singingsandhill.calendar.datedate.domain.participant.ParticipantColor;

/**
 * {@code /use-cases/{slug}} 상세 페이지의 읽기 전용 예시 달력 도메인 모델 (ADR datedate/ux/0007).
 *
 * <p>DB 조회나 클라이언트 JS 없이 서버에서 고정 시나리오 데이터를 렌더하며,
 * 실제 일정 화면({@code calendar.js}·{@code style.css})과 동일한 참여자 색상({@link ParticipantColor})
 * 및 겹침 색 농도 규칙({@code solo}, {@code heat-2}, {@code heat-3}, {@code heat-4}, {@code heat-5plus})을 사용한다.
 */
public record UseCaseSampleCalendar(
        String slug,
        int year,
        int month,
        String monthLabelKo,
        String monthLabelEn,
        String bestSummaryKo,
        String bestSummaryEn,
        List<SampleParticipant> participants,
        List<SampleCalendarCell> cells
) {

    public record SampleParticipant(String nameKo, String nameEn, String colorHex, Set<Integer> days) {
        public String name(boolean isEn) {
            return isEn ? nameEn : nameKo;
        }
    }

    public record SampleCalendarCell(int day, boolean empty, List<SampleParticipant> available) {
        public int count() {
            return available.size();
        }

        public String heatClass() {
            int n = available.size();
            if (n == 1) {
                return "solo";
            }
            if (n >= 5) {
                return "heat-5plus";
            }
            if (n >= 2) {
                return "heat-" + n;
            }
            return "";
        }

        public String soloColor() {
            return available.size() == 1 ? available.get(0).colorHex() : null;
        }

        public String names(boolean isEn) {
            return available.stream()
                    .map(p -> p.name(isEn))
                    .collect(Collectors.joining(", "));
        }
    }

    public String monthLabel(boolean isEn) {
        return isEn ? monthLabelEn : monthLabelKo;
    }

    public String bestSummary(boolean isEn) {
        return isEn ? bestSummaryEn : bestSummaryKo;
    }

    private static final Map<String, UseCaseSampleCalendar> SAMPLES = Map.of(
            "friend-meetup", build(
                    "friend-meetup", 2026, 10,
                    "2026년 10월", "October 2026",
                    "최다 겹침: 10월 17일(토) · 5/6명", "Top overlap: Sat, Oct 17 · 5 of 6",
                    List.of(
                            participant(0, "지수", "Jisu", Set.of(10, 16, 17, 24)),
                            participant(1, "민준", "Minjun", Set.of(9, 17, 18, 24)),
                            participant(2, "서연", "Seoyeon", Set.of(10, 17, 23, 25)),
                            participant(3, "현우", "Hyunwoo", Set.of(16, 17, 24)),
                            participant(4, "하은", "Haeun", Set.of(10, 11, 17, 31)),
                            participant(5, "도윤", "Doyun", Set.of(16, 18, 24, 31))
                    )
            ),
            "team-meeting", build(
                    "team-meeting", 2026, 10,
                    "2026년 10월", "October 2026",
                    "최다 겹침: 10월 14일(수) · 6/7명", "Top overlap: Wed, Oct 14 · 6 of 7",
                    List.of(
                            participant(0, "수진", "Sujin", Set.of(13, 14, 15, 21)),
                            participant(1, "태호", "Taeho", Set.of(12, 14, 21, 22)),
                            participant(2, "유나", "Yuna", Set.of(14, 15, 20, 21)),
                            participant(3, "재민", "Jaemin", Set.of(13, 14, 16, 22)),
                            participant(4, "소라", "Sora", Set.of(14, 15, 21, 23)),
                            participant(5, "준혁", "Junhyuk", Set.of(14, 19, 20)),
                            participant(6, "예린", "Yerin", Set.of(13, 15, 21))
                    )
            ),
            "travel-planning", build(
                    "travel-planning", 2026, 5,
                    "2026년 5월", "May 2026",
                    "전원 가능: 5월 7일(목)~10일(일) · 4/4명", "All 4 free: Thu–Sun, May 7–10 · 4 of 4",
                    List.of(
                            participant(0, "민지", "Minji", Set.of(6, 7, 8, 9, 10, 15, 16, 17)),
                            participant(1, "성훈", "Sunghoon", Set.of(7, 8, 9, 10, 11, 22, 23, 24)),
                            participant(2, "다혜", "Dahye", Set.of(7, 8, 9, 10, 14, 15, 16, 17)),
                            participant(3, "건우", "Geonwoo", Set.of(7, 8, 9, 10, 21, 22, 23))
                    )
            ),
            "study-group", build(
                    "study-group", 2026, 10,
                    "2026년 10월", "October 2026",
                    "정규 회차: 토요일(10·17·24일) · 4/5명", "Regular slot: Saturdays (Oct 10, 17, 24) · 4 of 5",
                    List.of(
                            participant(0, "지훈", "Jihoon", Set.of(10, 17, 21, 24, 31)),
                            participant(1, "은지", "Eunji", Set.of(3, 10, 17, 24, 28)),
                            participant(2, "동현", "Donghyun", Set.of(10, 14, 17, 21, 31)),
                            participant(3, "채원", "Chaewon", Set.of(3, 10, 21, 24)),
                            participant(4, "시우", "Siwoo", Set.of(3, 17, 24, 31))
                    )
            ),
            "club-activity", build(
                    "club-activity", 2026, 10,
                    "2026년 10월", "October 2026",
                    "이번 주 최다: 10월 17일(토) · 6/8명", "Peak attendance: Sat, Oct 17 · 6 of 8",
                    List.of(
                            participant(0, "민수", "Minsu", Set.of(3, 10, 17, 24)),
                            participant(1, "지연", "Jiyeon", Set.of(4, 10, 17, 25)),
                            participant(2, "정우", "Jungwoo", Set.of(10, 17, 18, 24)),
                            participant(3, "혜진", "Hyejin", Set.of(3, 17, 24, 31)),
                            participant(4, "승호", "Seungho", Set.of(10, 17, 25, 31)),
                            participant(5, "유진", "Yujin", Set.of(4, 11, 17, 24)),
                            participant(6, "상현", "Sanghyun", Set.of(3, 11, 18, 31)),
                            participant(7, "나연", "Nayeon", Set.of(4, 10, 18, 25))
                    )
            )
    );

    public static UseCaseSampleCalendar forSlug(String slug) {
        UseCaseSampleCalendar sample = SAMPLES.get(slug);
        if (sample == null) {
            throw new IllegalArgumentException("Unknown use-case slug: " + slug);
        }
        return sample;
    }

    private static SampleParticipant participant(int colorIndex, String nameKo, String nameEn, Set<Integer> days) {
        return new SampleParticipant(nameKo, nameEn, ParticipantColor.ofIndex(colorIndex).hexCode(), Set.copyOf(days));
    }

    private static UseCaseSampleCalendar build(
            String slug,
            int year,
            int month,
            String monthLabelKo,
            String monthLabelEn,
            String bestSummaryKo,
            String bestSummaryEn,
            List<SampleParticipant> participants
    ) {
        YearMonth ym = YearMonth.of(year, month);
        int firstDayOfWeek = LocalDate.of(year, month, 1).getDayOfWeek().getValue() % 7; // Sunday = 0
        int daysInMonth = ym.lengthOfMonth();

        List<SampleCalendarCell> cells = new ArrayList<>(firstDayOfWeek + daysInMonth);
        for (int i = 0; i < firstDayOfWeek; i++) {
            cells.add(new SampleCalendarCell(0, true, List.of()));
        }
        for (int day = 1; day <= daysInMonth; day++) {
            final int d = day;
            List<SampleParticipant> available = participants.stream()
                    .filter(p -> p.days().contains(d))
                    .toList();
            cells.add(new SampleCalendarCell(day, false, available));
        }

        return new UseCaseSampleCalendar(
                slug,
                year,
                month,
                monthLabelKo,
                monthLabelEn,
                bestSummaryKo,
                bestSummaryEn,
                List.copyOf(participants),
                List.copyOf(cells)
        );
    }
}
