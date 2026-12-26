package me.singingsandhill.calendar.trading.domain.position;

import me.singingsandhill.calendar.trading.domain.trade.TradeMode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

public class Position {

    private Long id;
    private final String market;
    private PositionStatus status;
    private BigDecimal entryPrice;
    private BigDecimal entryVolume;
    private BigDecimal entryAmount;
    private BigDecimal exitPrice;
    private BigDecimal exitVolume;
    private BigDecimal exitAmount;
    private BigDecimal realizedPnl;
    private BigDecimal realizedPnlPct;
    private BigDecimal stopLossPrice;
    private BigDecimal takeProfitPrice;
    private BigDecimal trailingStopPrice;
    private BigDecimal highWaterMark;
    private boolean trailingStopActive;
    private CloseReason closeReason;
    private final LocalDateTime openedAt;
    private LocalDateTime closedAt;
    private final LocalDateTime createdAt;
    private BigDecimal entryFee;
    private BigDecimal exitFee;
    private BigDecimal totalFees;

    // Issue #5: 청산 시도 추적 필드
    private boolean closingAttempted;
    private LocalDateTime lastCloseAttemptAt;
    private int closeAttemptCount;

    // ADR trading/observability/0004 — 진입 출처·보유 중 최저가·저장 시점 운영 모드 (도입 전 포지션은 null)
    private EntrySource entrySource;
    private BigDecimal lowWaterMark;
    private TradeMode mode;
    // 일봉 추세 전략에서 이 포지션을 맡은 이동평균 일수 (다른 진입 출처는 null, ADR trading/strategy/0012)
    private Integer trendMaDays;

    public Position(Long id, String market, PositionStatus status,
                    BigDecimal entryPrice, BigDecimal entryVolume, BigDecimal entryAmount,
                    BigDecimal exitPrice, BigDecimal exitVolume, BigDecimal exitAmount,
                    BigDecimal realizedPnl, BigDecimal realizedPnlPct,
                    BigDecimal stopLossPrice, BigDecimal takeProfitPrice,
                    BigDecimal trailingStopPrice, BigDecimal highWaterMark, boolean trailingStopActive,
                    CloseReason closeReason, LocalDateTime openedAt, LocalDateTime closedAt,
                    LocalDateTime createdAt, BigDecimal entryFee, BigDecimal exitFee, BigDecimal totalFees) {
        this.id = id;
        this.market = market;
        this.status = status;
        this.entryPrice = entryPrice;
        this.entryVolume = entryVolume;
        this.entryAmount = entryAmount;
        this.exitPrice = exitPrice;
        this.exitVolume = exitVolume;
        this.exitAmount = exitAmount;
        this.realizedPnl = realizedPnl;
        this.realizedPnlPct = realizedPnlPct;
        this.stopLossPrice = stopLossPrice;
        this.takeProfitPrice = takeProfitPrice;
        this.trailingStopPrice = trailingStopPrice;
        this.highWaterMark = highWaterMark;
        this.trailingStopActive = trailingStopActive;
        this.closeReason = closeReason;
        this.openedAt = openedAt;
        this.closedAt = closedAt;
        this.createdAt = createdAt != null ? createdAt : LocalDateTime.now();
        this.entryFee = entryFee;
        this.exitFee = exitFee;
        this.totalFees = totalFees;
        // 청산 시도 필드는 기본값으로 초기화
        this.closingAttempted = false;
        this.lastCloseAttemptAt = null;
        this.closeAttemptCount = 0;
    }

    public static Position open(String market, BigDecimal entryPrice, BigDecimal entryVolume,
                                 BigDecimal stopLossPrice, BigDecimal takeProfitPrice) {
        return open(market, entryPrice, entryVolume, stopLossPrice, takeProfitPrice, BigDecimal.ZERO);
    }

    public static Position open(String market, BigDecimal entryPrice, BigDecimal entryVolume,
                                 BigDecimal stopLossPrice, BigDecimal takeProfitPrice, BigDecimal entryFee) {
        BigDecimal entryAmount = entryPrice.multiply(entryVolume);
        Position position = new Position(null, market, PositionStatus.OPEN,
                entryPrice, entryVolume, entryAmount,
                null, null, null, null, null,
                stopLossPrice, takeProfitPrice, null, entryPrice, false, null,
                LocalDateTime.now(), null, LocalDateTime.now(),
                entryFee != null ? entryFee : BigDecimal.ZERO, null, null);
        position.lowWaterMark = entryPrice;   // HWM 과 같이 진입가에서 출발
        return position;
    }

    public void close(BigDecimal exitPrice, BigDecimal exitVolume, CloseReason reason) {
        close(exitPrice, exitVolume, reason, BigDecimal.ZERO);
    }

    public void close(BigDecimal exitPrice, BigDecimal exitVolume, CloseReason reason, BigDecimal exitFee) {
        // Issue #4: 상태 검증 - OPEN 상태에서만 close 가능
        if (this.status != PositionStatus.OPEN) {
            throw new IllegalStateException(
                    "Cannot close position " + id + ": current status is " + status + ", expected OPEN");
        }

        // 파라미터 검증
        if (exitPrice == null || exitPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Exit price must be positive");
        }
        if (exitVolume == null || exitVolume.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Exit volume must be positive");
        }

        this.exitPrice = exitPrice;
        this.exitVolume = exitVolume;
        this.exitAmount = exitPrice.multiply(exitVolume);
        this.exitFee = exitFee != null ? exitFee : BigDecimal.ZERO;
        this.totalFees = (this.entryFee != null ? this.entryFee : BigDecimal.ZERO)
                .add(this.exitFee);
        // P&L 계산 시 수수료 차감
        this.realizedPnl = exitAmount.subtract(entryAmount).subtract(totalFees);
        this.realizedPnlPct = realizedPnl.divide(entryAmount, 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100));
        this.closeReason = reason;
        this.status = PositionStatus.CLOSED;
        this.closedAt = LocalDateTime.now();
        // 청산 성공 시 플래그 초기화
        this.closingAttempted = false;
    }

    /**
     * 포지션이 close 가능한 상태인지 확인
     */
    public boolean canClose() {
        return this.status == PositionStatus.OPEN;
    }

    // Issue #5: 청산 시도 추적 메서드
    /**
     * 청산 시도 시작을 표시
     */
    public void markClosingAttempted() {
        this.closingAttempted = true;
        this.lastCloseAttemptAt = LocalDateTime.now();
        this.closeAttemptCount++;
    }

    /**
     * 청산 시도 플래그 초기화 (성공 시 또는 수동 리셋)
     */
    public void resetClosingAttempt() {
        this.closingAttempted = false;
    }

    /**
     * 청산 시도 중인지 확인
     */
    public boolean isClosingAttempted() {
        return closingAttempted;
    }

    /**
     * 재시도 가능 여부 확인
     * - 시도한 적이 없으면 즉시 가능
     * - 시도 횟수 3회 미만: 마지막 시도로부터 5분 경과 시
     * - 시도 횟수 3회 이상: 마지막 시도로부터 30분 백오프 후 (포기하지 않고 계속 재시도)
     */
    public boolean shouldRetryClose() {
        if (lastCloseAttemptAt == null) {
            return true;
        }
        if (closeAttemptCount >= 3) {
            // 3회 이상 실패 시 30분 백오프 (포기하지 않고 계속 재시도)
            return lastCloseAttemptAt.plusMinutes(30).isBefore(LocalDateTime.now());
        }
        return lastCloseAttemptAt.plusMinutes(5).isBefore(LocalDateTime.now());
    }

    public int getCloseAttemptCount() {
        return closeAttemptCount;
    }

    public LocalDateTime getLastCloseAttemptAt() {
        return lastCloseAttemptAt;
    }

    public BigDecimal calculateUnrealizedPnl(BigDecimal currentPrice) {
        BigDecimal currentValue = currentPrice.multiply(entryVolume);
        return currentValue.subtract(entryAmount);
    }

    public BigDecimal calculateUnrealizedPnlPct(BigDecimal currentPrice) {
        BigDecimal unrealizedPnl = calculateUnrealizedPnl(currentPrice);
        return unrealizedPnl.divide(entryAmount, 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100));
    }

    /**
     * 수수료를 포함한 미실현 손익 계산
     * 진입 수수료 + 예상 청산 수수료를 차감
     *
     * @param currentPrice 현재가
     * @param feeRate 수수료율 (예: 0.0025 = 0.25%)
     * @return 수수료 차감 후 미실현 손익
     */
    public BigDecimal calculateUnrealizedPnlWithFee(BigDecimal currentPrice, BigDecimal feeRate) {
        BigDecimal currentValue = currentPrice.multiply(entryVolume);
        BigDecimal estimatedExitFee = currentValue.multiply(feeRate).setScale(0, RoundingMode.UP);
        BigDecimal totalFees = (entryFee != null ? entryFee : BigDecimal.ZERO).add(estimatedExitFee);
        return currentValue.subtract(entryAmount).subtract(totalFees);
    }

    /**
     * 수수료를 포함한 미실현 손익률 계산
     *
     * @param currentPrice 현재가
     * @param feeRate 수수료율 (예: 0.0025 = 0.25%)
     * @return 수수료 차감 후 미실현 손익률 (%)
     */
    public BigDecimal calculateUnrealizedPnlPctWithFee(BigDecimal currentPrice, BigDecimal feeRate) {
        BigDecimal unrealizedPnl = calculateUnrealizedPnlWithFee(currentPrice, feeRate);
        return unrealizedPnl.divide(entryAmount, 4, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100));
    }

    public boolean shouldStopLoss(BigDecimal currentPrice) {
        return stopLossPrice != null && currentPrice.compareTo(stopLossPrice) <= 0;
    }

    public boolean shouldTakeProfit(BigDecimal currentPrice) {
        return takeProfitPrice != null && currentPrice.compareTo(takeProfitPrice) >= 0;
    }

    public boolean isOpen() {
        return status == PositionStatus.OPEN;
    }

    public void updateHighWaterMark(BigDecimal currentPrice) {
        if (this.highWaterMark == null || currentPrice.compareTo(this.highWaterMark) > 0) {
            this.highWaterMark = currentPrice;
        }
    }

    /** 보유 중 최저가 갱신 (리스크 루프가 손절 판정 전에 호출 — ADR trading/observability/0004). */
    public void updateLowWaterMark(BigDecimal currentPrice) {
        if (this.lowWaterMark == null || currentPrice.compareTo(this.lowWaterMark) < 0) {
            this.lowWaterMark = currentPrice;
        }
    }

    /** 최대 유리 폭(MFE, %) = (HWM / 진입가 − 1) × 100. 수수료 미차감 가격 폭. */
    public BigDecimal maxFavorableExcursionPct() {
        return excursionPct(highWaterMark);
    }

    /** 최대 불리 폭(MAE, %) = (LWM / 진입가 − 1) × 100. LWM 이 없는 과거 포지션은 null. */
    public BigDecimal maxAdverseExcursionPct() {
        return excursionPct(lowWaterMark);
    }

    private BigDecimal excursionPct(BigDecimal mark) {
        if (mark == null || entryPrice == null || entryPrice.signum() == 0) {
            return null;
        }
        return mark.divide(entryPrice, 8, RoundingMode.HALF_UP).subtract(BigDecimal.ONE)
                .multiply(BigDecimal.valueOf(100)).setScale(4, RoundingMode.HALF_UP);
    }

    public void activateTrailingStop(BigDecimal trailingStopPrice) {
        this.trailingStopActive = true;
        this.trailingStopPrice = trailingStopPrice;
    }

    public void updateTrailingStop(BigDecimal newTrailingStopPrice) {
        if (this.trailingStopPrice == null || newTrailingStopPrice.compareTo(this.trailingStopPrice) > 0) {
            this.trailingStopPrice = newTrailingStopPrice;
        }
    }

    public boolean shouldTrailingStop(BigDecimal currentPrice) {
        return trailingStopActive && trailingStopPrice != null &&
               currentPrice.compareTo(trailingStopPrice) <= 0;
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getMarket() { return market; }
    public PositionStatus getStatus() { return status; }
    public BigDecimal getEntryPrice() { return entryPrice; }
    public BigDecimal getEntryVolume() { return entryVolume; }
    public BigDecimal getEntryAmount() { return entryAmount; }
    public BigDecimal getExitPrice() { return exitPrice; }
    public BigDecimal getExitVolume() { return exitVolume; }
    public BigDecimal getExitAmount() { return exitAmount; }
    public BigDecimal getRealizedPnl() { return realizedPnl; }
    public BigDecimal getRealizedPnlPct() { return realizedPnlPct; }
    public BigDecimal getStopLossPrice() { return stopLossPrice; }
    public void setStopLossPrice(BigDecimal stopLossPrice) { this.stopLossPrice = stopLossPrice; }
    public BigDecimal getTakeProfitPrice() { return takeProfitPrice; }
    public void setTakeProfitPrice(BigDecimal takeProfitPrice) { this.takeProfitPrice = takeProfitPrice; }
    public BigDecimal getTrailingStopPrice() { return trailingStopPrice; }
    public void setTrailingStopPrice(BigDecimal trailingStopPrice) { this.trailingStopPrice = trailingStopPrice; }
    public BigDecimal getHighWaterMark() { return highWaterMark; }
    public void setHighWaterMark(BigDecimal highWaterMark) { this.highWaterMark = highWaterMark; }
    public boolean isTrailingStopActive() { return trailingStopActive; }
    public void setTrailingStopActive(boolean trailingStopActive) { this.trailingStopActive = trailingStopActive; }
    public CloseReason getCloseReason() { return closeReason; }
    public LocalDateTime getOpenedAt() { return openedAt; }
    public LocalDateTime getClosedAt() { return closedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public BigDecimal getEntryFee() { return entryFee; }
    public BigDecimal getExitFee() { return exitFee; }
    public BigDecimal getTotalFees() { return totalFees; }

    // 청산 시도 추적 필드 setter (DB 복원용)
    public void setClosingAttempted(boolean closingAttempted) { this.closingAttempted = closingAttempted; }
    public void setLastCloseAttemptAt(LocalDateTime lastCloseAttemptAt) { this.lastCloseAttemptAt = lastCloseAttemptAt; }
    public void setCloseAttemptCount(int closeAttemptCount) { this.closeAttemptCount = closeAttemptCount; }

    public EntrySource getEntrySource() { return entrySource; }
    public void setEntrySource(EntrySource entrySource) { this.entrySource = entrySource; }
    public BigDecimal getLowWaterMark() { return lowWaterMark; }
    public void setLowWaterMark(BigDecimal lowWaterMark) { this.lowWaterMark = lowWaterMark; }
    public TradeMode getMode() { return mode; }
    public void setMode(TradeMode mode) { this.mode = mode; }
    public Integer getTrendMaDays() { return trendMaDays; }
    public void setTrendMaDays(Integer trendMaDays) { this.trendMaDays = trendMaDays; }
}
