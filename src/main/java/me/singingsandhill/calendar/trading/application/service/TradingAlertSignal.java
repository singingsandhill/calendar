package me.singingsandhill.calendar.trading.application.service;

import me.singingsandhill.calendar.trading.domain.event.TradingEventLevel;

/** 기록된 트레이딩 이벤트 — 알림 메일 판단용 (ADR stock/observability/0006). */
public record TradingAlertSignal(TradingEventLevel level, String eventType, String market, String message) {}
