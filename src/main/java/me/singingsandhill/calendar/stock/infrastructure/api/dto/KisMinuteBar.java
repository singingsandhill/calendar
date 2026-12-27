package me.singingsandhill.calendar.stock.infrastructure.api.dto;

/**
 * 주식일별분봉조회(FHKST03010230) output2 한 행 — 1분봉.
 *
 * @param date  stck_bsop_date (yyyyMMdd)
 * @param time  stck_cntg_hour (HHmmss)
 * @param close stck_prpr (그 분의 마지막 체결가)
 * @param volume cntg_vol (그 분의 체결 거래량)
 */
public record KisMinuteBar(
    String date,
    String time,
    int open,
    int high,
    int low,
    int close,
    long volume
) {}
