package me.singingsandhill.calendar.stock.domain.bar;

import java.time.LocalDate;
import java.util.List;

/**
 * 분봉·유니버스 기록·수집 장부 저장소 (Port, ADR stock/observability/0005).
 */
public interface MinuteBarRepository {

    /**
     * 종목·날짜 하나를 한 트랜잭션으로 교체한다: 기존 분봉 삭제 → 배치 삽입 → 장부 갱신.
     * 같은 종목·날짜를 몇 번 다시 받아도 행이 늘지 않고, 중간 실패 시 전부 되돌아간다.
     */
    void replaceDay(LocalDate tradeDate, String stockCode, List<MinuteBar> bars, BarFetchLog log);

    /** 분봉 없이 장부만 남긴다 (FAILED·NO_DATA). */
    void saveFetchLog(BarFetchLog log);

    List<BarFetchLog> findFetchLogs(LocalDate from, LocalDate to);

    /** 그날 모든 종목의 분봉 (종목, 분 오름차순) — 리플레이가 날짜 단위로 읽는다. */
    List<MinuteBar> findByDate(LocalDate tradeDate);

    /** 유니버스 기록 MERGE — 같은 (날짜, 종목)은 덮어쓴다. */
    void saveUniverse(List<UniverseDayEntry> entries);

    List<UniverseDayEntry> findUniverse(LocalDate tradeDate);

    /** 보관 기간이 지난 분봉·장부·유니버스를 지운다. 지운 분봉 행 수를 돌려준다. */
    int deleteBefore(LocalDate tradeDate);
}
