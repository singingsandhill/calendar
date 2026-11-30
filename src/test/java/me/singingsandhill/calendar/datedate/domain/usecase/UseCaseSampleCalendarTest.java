package me.singingsandhill.calendar.datedate.domain.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class UseCaseSampleCalendarTest {

    @Test
    @DisplayName("UseCaseSlugs.ALL 의 모든 슬러그가 유효한 예시 달력(정확한 첫 요일 빈 셀·월 전체 일수·참여자 색상)을 갖는다")
    void everyUseCaseSlugHasValidSampleCalendar() {
        for (String slug : UseCaseSlugs.ALL) {
            UseCaseSampleCalendar sample = UseCaseSampleCalendar.forSlug(slug);
            int expectedLeading = LocalDate.of(sample.year(), sample.month(), 1).getDayOfWeek().getValue() % 7;
            int expectedDays = YearMonth.of(sample.year(), sample.month()).lengthOfMonth();

            assertThat(sample.slug()).isEqualTo(slug);
            assertThat(sample.participants()).isNotEmpty();
            assertThat(sample.cells()).hasSize(expectedLeading + expectedDays);

            List<UseCaseSampleCalendar.SampleCalendarCell> leading = sample.cells().subList(0, expectedLeading);
            assertThat(leading).allMatch(UseCaseSampleCalendar.SampleCalendarCell::empty);

            List<UseCaseSampleCalendar.SampleCalendarCell> dayCells = sample.cells().subList(expectedLeading, sample.cells().size());
            assertThat(dayCells).noneMatch(UseCaseSampleCalendar.SampleCalendarCell::empty);
            assertThat(dayCells.get(0).day()).isEqualTo(1);
            assertThat(dayCells.get(dayCells.size() - 1).day()).isEqualTo(expectedDays);

            assertThat(sample.monthLabel(false)).isNotBlank();
            assertThat(sample.monthLabel(true)).isNotBlank();
            assertThat(sample.bestSummary(false)).isNotBlank();
            assertThat(sample.bestSummary(true)).isNotBlank();
        }
    }

    @Test
    @DisplayName("슬러그별 최다 겹침 날짜와 인원이 sample.body 스토리와 일치한다")
    void peakOverlapMatchesUseCaseStory() {
        assertPeak("friend-meetup", 17, 5, "heat-5plus");
        assertPeak("team-meeting", 14, 6, "heat-5plus");
        assertPeak("travel-planning", 7, 4, "heat-4");
        assertPeak("travel-planning", 8, 4, "heat-4");
        assertPeak("travel-planning", 9, 4, "heat-4");
        assertPeak("travel-planning", 10, 4, "heat-4");
        assertPeak("study-group", 10, 4, "heat-4");
        assertPeak("study-group", 17, 4, "heat-4");
        assertPeak("study-group", 24, 4, "heat-4");
        assertPeak("club-activity", 17, 6, "heat-5plus");
    }

    private static void assertPeak(String slug, int day, int expectedCount, String expectedHeatClass) {
        UseCaseSampleCalendar sample = UseCaseSampleCalendar.forSlug(slug);
        UseCaseSampleCalendar.SampleCalendarCell cell = sample.cells().stream()
                .filter(c -> !c.empty() && c.day() == day)
                .findFirst()
                .orElseThrow();

        assertThat(cell.count()).as("%s day %d count", slug, day).isEqualTo(expectedCount);
        assertThat(cell.heatClass()).as("%s day %d heatClass", slug, day).isEqualTo(expectedHeatClass);
    }
}
