package me.singingsandhill.calendar.stock.application.replay;

import me.singingsandhill.calendar.stock.application.service.PullbackDetectionService;
import me.singingsandhill.calendar.stock.application.service.StockRiskService;
import me.singingsandhill.calendar.stock.domain.position.ExitRules;
import me.singingsandhill.calendar.stock.domain.stock.EntryGate;
import me.singingsandhill.calendar.stock.domain.stock.PullbackStateMachine;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;

import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * 리플레이 설정 — 운영과 같은 {@link StockProperties} 에서 같은 빌더로 만든다(설정 표류 방지, ADR stock/observability/0005).
 *
 * @param assumeStrengthPass  분봉으로 재현할 수 없는 체결강도 조건을 통과로 볼지
 * @param assumeImbalancePass 분봉으로 재현할 수 없는 호가 불균형 조건을 통과로 볼지
 * @param selectedOnly        true 면 그날 스크리닝 선정 종목만(현행 재현), false 면 갭 [minGap, maxGap] 종목
 */
public record StockReplayConfig(
    String name,
    PullbackStateMachine.Thresholds thresholds,
    EntryGate.Params gate,
    boolean assumeStrengthPass,
    boolean assumeImbalancePass,
    ExitRules.Params exit,
    BigDecimal pullbackStopBufferPercent,
    BigDecimal maxStopLossPercent,
    BigDecimal trailingStopPercent,
    BigDecimal effectiveExitCostRate,
    BigDecimal commissionRate,
    StockProperties.Risk risk,
    BigDecimal paperSlippageRate,
    int maxPositions,
    int maxDailyStopLosses,
    BigDecimal positionSizeRatio,
    BigDecimal maxPositionSize,
    BigDecimal paperCash,
    LocalTime tradingLoopStart,
    LocalTime finalExit,
    boolean selectedOnly,
    BigDecimal minGapPercent,
    BigDecimal maxGapPercent
) {

    public static StockReplayConfig from(String name, StockProperties p) {
        StockProperties.Risk r = p.getRisk();
        return new StockReplayConfig(
            name,
            PullbackDetectionService.thresholds(p.getEntry()),
            PullbackDetectionService.gateParams(p.getEntry()),
            true,
            true,
            StockRiskService.exitParams(p),
            r.getPullbackStopBufferPercent(),
            r.getMaxStopLossPercent(),
            r.getTrailingStopPercent(),
            r.getEffectiveExitCostRate(),
            r.getCommissionRate(),
            r,
            p.getPaper().getSlippagePercent().divide(new BigDecimal("100")),
            p.getBot().getMaxPositions(),
            r.getMaxDailyStopLosses(),
            r.getPositionSizeRatio(),
            p.getBot().getMaxPositionSize(),
            p.getBot().getPaperCash(),
            LocalTime.parse(p.getTrading().getTradingLoopStart()),
            LocalTime.parse(p.getExit().getFinalExitTime()),
            true,
            p.getScreening().getFloorGapPercent(),
            p.getScoring().getFloorMaxGap());
    }

    public StockReplayConfig withName(String n) {
        return new StockReplayConfig(n, thresholds, gate, assumeStrengthPass, assumeImbalancePass, exit,
            pullbackStopBufferPercent, maxStopLossPercent, trailingStopPercent, effectiveExitCostRate, commissionRate,
            risk, paperSlippageRate, maxPositions, maxDailyStopLosses, positionSizeRatio, maxPositionSize, paperCash,
            tradingLoopStart, finalExit, selectedOnly, minGapPercent, maxGapPercent);
    }

    public StockReplayConfig withUniverse(boolean selected, BigDecimal minGap, BigDecimal maxGap) {
        return new StockReplayConfig(name, thresholds, gate, assumeStrengthPass, assumeImbalancePass, exit,
            pullbackStopBufferPercent, maxStopLossPercent, trailingStopPercent, effectiveExitCostRate, commissionRate,
            risk, paperSlippageRate, maxPositions, maxDailyStopLosses, positionSizeRatio, maxPositionSize, paperCash,
            tradingLoopStart, finalExit, selected, minGap, maxGap);
    }

    public StockReplayConfig withThresholds(PullbackStateMachine.Thresholds t) {
        return new StockReplayConfig(name, t, gate, assumeStrengthPass, assumeImbalancePass, exit,
            pullbackStopBufferPercent, maxStopLossPercent, trailingStopPercent, effectiveExitCostRate, commissionRate,
            risk, paperSlippageRate, maxPositions, maxDailyStopLosses, positionSizeRatio, maxPositionSize, paperCash,
            tradingLoopStart, finalExit, selectedOnly, minGapPercent, maxGapPercent);
    }

    public StockReplayConfig withDailyStopLimit(int limit) {
        return new StockReplayConfig(name, thresholds, gate, assumeStrengthPass, assumeImbalancePass, exit,
            pullbackStopBufferPercent, maxStopLossPercent, trailingStopPercent, effectiveExitCostRate, commissionRate,
            risk, paperSlippageRate, maxPositions, limit, positionSizeRatio, maxPositionSize, paperCash,
            tradingLoopStart, finalExit, selectedOnly, minGapPercent, maxGapPercent);
    }

    public StockReplayConfig withPaperCash(BigDecimal cash) {
        return new StockReplayConfig(name, thresholds, gate, assumeStrengthPass, assumeImbalancePass, exit,
            pullbackStopBufferPercent, maxStopLossPercent, trailingStopPercent, effectiveExitCostRate, commissionRate,
            risk, paperSlippageRate, maxPositions, maxDailyStopLosses, positionSizeRatio, maxPositionSize, cash,
            tradingLoopStart, finalExit, selectedOnly, minGapPercent, maxGapPercent);
    }
}
