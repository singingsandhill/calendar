package me.singingsandhill.calendar.stock.infrastructure.persistence.entity;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;

/** (trade_date, stock_code) 복합키 — 유니버스 기록·수집 장부 공용. */
public class StockDayCodeKey implements Serializable {

    private LocalDate tradeDate;
    private String stockCode;

    public StockDayCodeKey() {}

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof StockDayCodeKey k)) return false;
        return Objects.equals(tradeDate, k.tradeDate) && Objects.equals(stockCode, k.stockCode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tradeDate, stockCode);
    }
}
