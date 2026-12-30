package me.singingsandhill.calendar.common.presentation.time;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * 저장 시각(JVM 기본 시간대의 LocalDateTime)을 한국 시각으로 바꾼다 (ADR stock/observability/0006).
 *
 * 운영 컨테이너는 TZ 가 호스트(UTC)라 {@code LocalDateTime.now()} 로 저장된 시각이 UTC 다. 그대로 내보내면 화면이 9시간
 * 어긋난다(09:33 진입이 00:33 으로 보이고, 브라우저는 시간대 없는 문자열을 한국 시각으로 읽어 보유 시간이 9시간 늘어난다).
 * 화면·API 출력 직전에만 바꾸고 저장 값은 건드리지 않는다. 개발 PC(KST JVM)에서는 바뀌지 않는다.
 */
public final class ServerTime {

    public static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private ServerTime() {}

    /** JVM 기본 시간대 기준 저장 시각 → 오프셋이 붙은 한국 시각 (JSON 으로 내보내면 브라우저가 정확히 읽는다). */
    public static OffsetDateTime kst(LocalDateTime jvmLocal) {
        return kst(jvmLocal, ZoneId.systemDefault());
    }

    static OffsetDateTime kst(LocalDateTime jvmLocal, ZoneId jvmZone) {
        if (jvmLocal == null) {
            return null;
        }
        return jvmLocal.atZone(jvmZone).withZoneSameInstant(KST).toOffsetDateTime();
    }

    /** 같은 변환의 벽시계 값 (템플릿 표시·시간대 구간 계산용). */
    public static LocalDateTime kstLocal(LocalDateTime jvmLocal) {
        OffsetDateTime t = kst(jvmLocal);
        return t == null ? null : t.toLocalDateTime();
    }

    /** JSON 문자열용 — null 이면 null. */
    public static String kstString(LocalDateTime jvmLocal) {
        OffsetDateTime t = kst(jvmLocal);
        return t == null ? null : t.toString();
    }
}
