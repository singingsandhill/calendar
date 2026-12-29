package me.singingsandhill.calendar.stock.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 분봉 수집 장부 — 종목·날짜마다 한 줄 (ADR stock/observability/0005). 스키마 생성 전용, 읽기·쓰기는 JdbcTemplate.
 */
@Entity
@Table(name = "stock_bar_fetch_log")
@IdClass(StockDayCodeKey.class)
public class StockBarFetchLogJpaEntity {

    @Id
    @Column(name = "trade_date", nullable = false)
    private LocalDate tradeDate;

    @Id
    @Column(name = "stock_code", nullable = false, length = 10)
    private String stockCode;

    @Column(name = "status", nullable = false, length = 10)
    private String status;

    @Column(name = "bar_count", nullable = false)
    private short barCount;

    @Column(name = "attempts", nullable = false)
    private short attempts;

    @Column(name = "fetched_at", nullable = false)
    private LocalDateTime fetchedAt;

    protected StockBarFetchLogJpaEntity() {}
}
