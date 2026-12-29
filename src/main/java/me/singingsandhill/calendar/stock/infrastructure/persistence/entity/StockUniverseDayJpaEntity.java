package me.singingsandhill.calendar.stock.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 그날 유니버스 전체와 시가 갭 (ADR stock/observability/0005) — 스키마 생성 전용, 읽기·쓰기는 JdbcTemplate.
 */
@Entity
@Table(name = "stock_universe_day")
@IdClass(StockDayCodeKey.class)
public class StockUniverseDayJpaEntity {

    @Id
    @Column(name = "trade_date", nullable = false)
    private LocalDate tradeDate;

    @Id
    @Column(name = "stock_code", nullable = false, length = 10)
    private String stockCode;

    @Column(name = "source", nullable = false, length = 10)
    private String source;

    @Column(name = "gap_percent", precision = 7, scale = 2)
    private BigDecimal gapPercent;

    @Column(name = "selected", nullable = false)
    private boolean selected;

    protected StockUniverseDayJpaEntity() {}
}
