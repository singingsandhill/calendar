package me.singingsandhill.calendar.datedate.application.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * /insights/trends 모임 데이터 리포트 (ADR datedate/domain/0013, 0016). 블록은 표본 하한 미달이면 null — 템플릿이 숨긴다.
 */
public record MeetupReportDto(LocalDate asOf, WeekdayBlock weekdays, MonthlyBlock monthly, LeadTimeBlock leadTime,
                              ConsensusBlock consensus) {

    /** key 는 메시지 키 꼬리(요일은 DayOfWeek.name(), 리드타임은 D0_6 등), percent 는 정수 %(블록 합계 100). */
    public record Share(String key, int percent) {
    }

    public record WeekdayBlock(int sampleSize, List<Share> shares) {

        /** 최대·최소 비율 차가 이 값(%p) 이하면 막대 대신 한 문장으로 보여 준다 (ADR datedate/domain/0016). */
        public static final int FLAT_SPREAD_MAX = 3;

        public int minPercent() {
            return shares.stream().mapToInt(Share::percent).min().orElse(0);
        }

        public int maxPercent() {
            return shares.stream().mapToInt(Share::percent).max().orElse(0);
        }

        public boolean isFlat() {
            return maxPercent() - minPercent() <= FLAT_SPREAD_MAX;
        }
    }

    public record MonthCount(int year, int month, int count, int barPercent, boolean inProgress) {
    }

    public record MonthlyBlock(int total, List<MonthCount> months) {
    }

    public record LeadTimeBlock(int sampleSize, int medianDays, List<Share> buckets) {
    }

    /**
     * 두 명 이상이 날짜를 고른 일정에서 최다 겹침일에 빠진 인원 분포. buckets key = ALL / MISSING_ONE / MISSING_TWO_PLUS,
     * medianPickedDates = 그 일정들의 참여자 1명이 고른 날짜 수 중앙값(아래쪽).
     */
    public record ConsensusBlock(int sampleSize, int medianPickedDates, List<Share> buckets) {
    }

    public boolean hasAnyBlock() {
        return weekdays != null || monthly != null || leadTime != null || consensus != null;
    }
}
