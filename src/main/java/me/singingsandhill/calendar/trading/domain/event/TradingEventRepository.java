package me.singingsandhill.calendar.trading.domain.event;

import java.util.List;

public interface TradingEventRepository {
    TradingEvent save(TradingEvent event);
    List<TradingEvent> findRecent(int limit);
    List<TradingEvent> findRecentByMinLevel(TradingEventLevel minLevel, int limit);
    /** 한 종류 이벤트를 since(저장 시각 기준) 이후 오래된 순으로 — 검증 카드의 판정 누락일 계산용. */
    List<TradingEvent> findByEventTypeSince(String eventType, java.time.LocalDateTime since);
}
