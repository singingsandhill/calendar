package me.singingsandhill.calendar.stock.domain.bar;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 그날 유니버스의 종목 하나와 시가 갭 (ADR stock/observability/0005).
 *
 * 스크리닝 STOCK 테이블은 선정 종목(최대 10)만 남겨, 탈락 종목이 사라져 필터 검증이 편향된다.
 * 이 기록은 유니버스 전체를 남긴다. gapPercent 는 일봉 시가/전일 종가 기준(09:20 현재가 갭과 다름).
 *
 * @param source   PINNED / FALLBACK / RANK / SCREENED(그날 STOCK 에만 있던 종목) / PROXY(지수 대용 ETF)
 * @param selected 그날 스크리닝 선정(STOCK 테이블에 존재) 여부
 */
public record UniverseDayEntry(
    LocalDate tradeDate,
    String stockCode,
    String source,
    BigDecimal gapPercent,
    boolean selected
) {}
