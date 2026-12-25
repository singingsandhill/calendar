package me.singingsandhill.calendar.stock.domain.bar;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeMap;

/**
 * 수집·리플레이 공용 분봉 창: 09:00(0) ~ 11:30(150), 151분 (ADR stock/observability/0005).
 *
 * 최종 청산이 11:20 이라 10분 여유를 둔다. 창 밖 분봉은 저장하지 않는다.
 */
public final class MinuteBarWindow {

    public static final LocalTime START = LocalTime.of(9, 0);
    public static final LocalTime END = LocalTime.of(11, 30);
    public static final int SIZE = 151;

    private MinuteBarWindow() {}

    /** 창 안이면 0~150, 밖이면 -1. 초는 버린다. */
    public static int indexOf(LocalTime time) {
        if (time == null) {
            return -1;
        }
        int idx = (time.getHour() * 60 + time.getMinute()) - (START.getHour() * 60 + START.getMinute());
        return idx >= 0 && idx < SIZE ? idx : -1;
    }

    public static LocalTime timeOf(int minuteIdx) {
        return START.plusMinutes(minuteIdx);
    }

    /**
     * 여러 응답의 분봉을 분 번호로 합친다. 같은 분이 겹치면 나중 것이 남는다(호출 경계 09:30 부근 중복 제거).
     * 결과는 분 번호 오름차순.
     */
    public static List<MinuteBar> merge(Collection<MinuteBar> bars) {
        TreeMap<Integer, MinuteBar> byMinute = new TreeMap<>();
        for (MinuteBar b : bars) {
            byMinute.put(b.minuteIdx(), b);
        }
        return new ArrayList<>(byMinute.values());
    }
}
