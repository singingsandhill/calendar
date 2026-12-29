package me.singingsandhill.calendar.stock.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 1분봉 압축 테이블 (ADR stock/observability/0005) — 스키마 생성(ddl-auto) 전용.
 *
 * 읽기·쓰기는 {@code MinuteBarJdbcAdapter} 가 JdbcTemplate 배치로 한다. 대리키(IDENTITY)가 없어
 * 인덱스는 기본키 (trade_date, stock_code, minute_idx) 하나뿐이고, 리플레이의 날짜 단위 조회가 그 앞부분 범위 검색이 된다.
 */
@Entity
@Table(name = "stock_minute_bar")
@IdClass(StockMinuteBarJpaEntity.Key.class)
public class StockMinuteBarJpaEntity {

    @Id
    @Column(name = "trade_date", nullable = false)
    private LocalDate tradeDate;

    @Id
    @Column(name = "stock_code", nullable = false, length = 10)
    private String stockCode;

    @Id
    @Column(name = "minute_idx", nullable = false)
    private short minuteIdx;

    @Column(name = "open_price", nullable = false)
    private int openPrice;

    @Column(name = "high_price", nullable = false)
    private int highPrice;

    @Column(name = "low_price", nullable = false)
    private int lowPrice;

    @Column(name = "close_price", nullable = false)
    private int closePrice;

    @Column(name = "volume", nullable = false)
    private long volume;

    protected StockMinuteBarJpaEntity() {}

    public static class Key implements Serializable {
        private LocalDate tradeDate;
        private String stockCode;
        private short minuteIdx;

        public Key() {}

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Key k)) return false;
            return minuteIdx == k.minuteIdx && Objects.equals(tradeDate, k.tradeDate)
                && Objects.equals(stockCode, k.stockCode);
        }

        @Override
        public int hashCode() {
            return Objects.hash(tradeDate, stockCode, minuteIdx);
        }
    }
}
