package me.singingsandhill.calendar.common.presentation.time;

import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 템플릿에서 저장 시각을 한국 시각으로 찍는다 — {@code ${@kst.format(pos.enteredAt, 'HH:mm:ss')}} (ServerTime 참고).
 */
@Component("kst")
public class KstFormatter {

    public String format(LocalDateTime jvmLocal, String pattern) {
        LocalDateTime t = ServerTime.kstLocal(jvmLocal);
        return t == null ? "-" : t.format(DateTimeFormatter.ofPattern(pattern));
    }

    public LocalDateTime of(LocalDateTime jvmLocal) {
        return ServerTime.kstLocal(jvmLocal);
    }
}
