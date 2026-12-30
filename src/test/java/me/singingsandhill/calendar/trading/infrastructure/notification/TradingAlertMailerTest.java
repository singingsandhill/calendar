package me.singingsandhill.calendar.trading.infrastructure.notification;

import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import me.singingsandhill.calendar.trading.application.service.TradingAlertSignal;
import me.singingsandhill.calendar.trading.domain.event.TradingEventLevel;
import me.singingsandhill.calendar.trading.infrastructure.config.TradingProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TradingAlertMailerTest {

    private static TradingAlertSignal sig(TradingEventLevel level, String type) {
        return new TradingAlertSignal(level, type, "KRW-BTC", "msg");
    }

    @Test
    void alertsOnStopRestartAndCritical() {
        assertThat(TradingAlertMailer.shouldAlert(sig(TradingEventLevel.WARNING, "RECOVERY_RESUMED"))).isTrue();
        assertThat(TradingAlertMailer.shouldAlert(sig(TradingEventLevel.WARNING, "BOT_STOPPED"))).isTrue();
        assertThat(TradingAlertMailer.shouldAlert(sig(TradingEventLevel.CRITICAL, "ORDER_FAILED"))).isTrue();
        assertThat(TradingAlertMailer.shouldAlert(sig(TradingEventLevel.NOTICE, "TREND_DECISION"))).isFalse();
    }

    @Test
    void subjectSaysStartIsNeeded() {
        assertThat(TradingAlertMailer.subject(sig(TradingEventLevel.WARNING, "RECOVERY_RESUMED"), "PAPER"))
            .isEqualTo("[Coin Bot PAPER][WARNING] 재시작 — 보호 모드, Start 필요");
        assertThat(TradingAlertMailer.needsStart(sig(TradingEventLevel.WARNING, "RECOVERY_RESUMED"))).isTrue();
        assertThat(TradingAlertMailer.needsStart(sig(TradingEventLevel.NOTICE, "BOT_AUTO_STARTED"))).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void sameTypeIsThrottledFor30Minutes() {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        StockProperties stock = new StockProperties();
        stock.getMail().setEnabled(true);
        stock.getMail().setTo("admin@example.com");
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-28T00:00:00Z"));
        Clock clock = new Clock() {
            public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(java.time.ZoneId zone) { return this; }
            public Instant instant() { return now.get(); }
        };
        TradingAlertMailer mailer = new TradingAlertMailer(provider, stock, new TradingProperties(), clock);

        mailer.on(sig(TradingEventLevel.WARNING, "RECOVERY_RESUMED"));
        mailer.on(sig(TradingEventLevel.WARNING, "RECOVERY_RESUMED"));   // 같은 종류 즉시 반복 → 무시
        verify(provider, timeout(2000).times(1)).getIfAvailable();

        now.set(now.get().plusSeconds(31 * 60));
        mailer.on(sig(TradingEventLevel.WARNING, "RECOVERY_RESUMED"));
        verify(provider, timeout(2000).times(2)).getIfAvailable();
    }

    @Test
    @SuppressWarnings("unchecked")
    void disabledMailSendsNothing() throws Exception {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        StockProperties stock = new StockProperties();
        stock.getMail().setEnabled(false);
        TradingAlertMailer mailer = new TradingAlertMailer(provider, stock, new TradingProperties(), Clock.systemUTC());
        mailer.on(sig(TradingEventLevel.CRITICAL, "BOT_STOPPED"));
        Thread.sleep(200);
        verify(provider, times(0)).getIfAvailable();
    }
}
