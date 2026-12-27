package me.singingsandhill.calendar.datedate.domain.release;

import java.time.LocalDate;
import java.util.List;

/**
 * /updates 업데이트 소식의 단일 진실원 (ADR common/seo/0022).
 *
 * <p>사용자가 화면에서 체감하는, 배포된 변경만 싣는다. 내부 리팩터링·SEO 설정·관리자 기능은 싣지 않는다.
 * 최신순으로 유지하고, 새 항목은 맨 앞에 추가한다. 미래 날짜는 금지(ReleaseNotesTest).
 */
public final class ReleaseNotes {

    public static final List<ReleaseNote> ALL = List.of(
            new ReleaseNote("restore-and-remember", LocalDate.of(2026, 12, 27), 3),
            new ReleaseNote("edit-mode-tool-examples", LocalDate.of(2026, 12, 27), 3),
            new ReleaseNote("kakao-share",        LocalDate.of(2026, 12, 19), 3),
            new ReleaseNote("tools-hub",          LocalDate.of(2026, 12, 13), 3),
            new ReleaseNote("holiday-date-diff",  LocalDate.of(2026, 11, 30), 2),
            new ReleaseNote("my-page-cards",      LocalDate.of(2026, 10, 27), 2),
            new ReleaseNote("ten-participants",   LocalDate.of(2026, 10, 14), 2),
            new ReleaseNote("time-voting",        LocalDate.of(2026, 9, 26), 2),
            new ReleaseNote("guides-hub",         LocalDate.of(2026, 9, 10), 1),
            new ReleaseNote("kakao-login-recap",  LocalDate.of(2026, 7, 17), 3),
            new ReleaseNote("date-diff",          LocalDate.of(2026, 5, 25), 1),
            new ReleaseNote("about-trends",       LocalDate.of(2026, 5, 21), 2),
            new ReleaseNote("guide-use-cases",    LocalDate.of(2026, 4, 7), 3),
            new ReleaseNote("place-menu-voting",  LocalDate.of(2025, 12, 20), 3),
            new ReleaseNote("launch",             LocalDate.of(2025, 12, 14), 2)
    );

    private ReleaseNotes() {
    }

    /** 가장 최근 소식의 날짜 — sitemap lastmod 와 화면의 "최종 업데이트" 표시. */
    public static LocalDate latestDate() {
        return ALL.get(0).date();
    }
}
