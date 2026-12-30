package me.singingsandhill.calendar.common.presentation.time;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class ServerTimeTest {

    @Test
    void utcStoredTimeBecomesKstWithOffset() {
        // 운영 JVM(UTC)에 00:33 으로 저장된 진입 = 한국 09:33
        var kst = ServerTime.kst(LocalDateTime.of(2026, 12, 26, 0, 33, 12), ZoneOffset.UTC);
        assertThat(kst.toString()).isEqualTo("2026-12-26T09:33:12+09:00");
    }

    @Test
    void kstJvmIsUnchanged() {
        var kst = ServerTime.kst(LocalDateTime.of(2026, 12, 26, 9, 33), ZoneId.of("Asia/Seoul"));
        assertThat(kst.toLocalDateTime()).isEqualTo(LocalDateTime.of(2026, 12, 26, 9, 33));
    }

    @Test
    void nullStaysNull() {
        assertThat(ServerTime.kst(null)).isNull();
        assertThat(ServerTime.kstLocal(null)).isNull();
        assertThat(ServerTime.kstString(null)).isNull();
        assertThat(new KstFormatter().format(null, "HH:mm")).isEqualTo("-");
    }
}
