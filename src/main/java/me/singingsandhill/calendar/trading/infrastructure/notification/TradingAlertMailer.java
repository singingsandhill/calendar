package me.singingsandhill.calendar.trading.infrastructure.notification;

import jakarta.mail.internet.MimeMessage;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import me.singingsandhill.calendar.trading.application.service.TradingAlertSignal;
import me.singingsandhill.calendar.trading.domain.event.TradingEventLevel;
import me.singingsandhill.calendar.trading.infrastructure.config.TradingProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 코인 봇 정지·재시작·CRITICAL 이벤트를 관리자 메일로 보낸다 (ADR stock/observability/0006).
 *
 * 재시작하면 봇이 매도만 하는 보호 모드(RECOVERY_RESUMED)로 떠서 사람이 Start 를 눌러야 하는데, 화면을 열기 전에는 알 길이
 * 없었다. 수신자·사용 여부는 주식 봇 메일 설정(stock.mail.enabled / to)을 같이 쓴다 — 관리자 메일이 하나뿐이라서.
 * 같은 종류는 30분에 한 번만 보낸다. 발송은 별도 스레드에서 해 매매 루프를 붙잡지 않는다.
 */
@Component
public class TradingAlertMailer {

    private static final Logger log = LoggerFactory.getLogger(TradingAlertMailer.class);
    static final Set<String> ALWAYS = Set.of("BOT_STOPPED", "RECOVERY_RESUMED", "BOT_AUTO_STARTED");
    static final Duration THROTTLE = Duration.ofMinutes(30);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.of("Asia/Seoul"));

    private final ObjectProvider<JavaMailSender> mailSender;
    private final StockProperties stockProperties;
    private final TradingProperties tradingProperties;
    private final Clock clock;
    private final Map<String, Instant> lastSent = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "trading-alert-mail");
        t.setDaemon(true);
        return t;
    });

    public TradingAlertMailer(ObjectProvider<JavaMailSender> mailSender, StockProperties stockProperties,
                              TradingProperties tradingProperties, Clock clock) {
        this.mailSender = mailSender;
        this.stockProperties = stockProperties;
        this.tradingProperties = tradingProperties;
        this.clock = clock;
    }

    static boolean shouldAlert(TradingAlertSignal s) {
        return s.level() == TradingEventLevel.CRITICAL || ALWAYS.contains(s.eventType());
    }

    @EventListener
    public void on(TradingAlertSignal signal) {
        if (!shouldAlert(signal) || !stockProperties.getMail().isEnabled()) {
            return;
        }
        String to = stockProperties.getMail().getTo();
        if (to == null || to.isBlank()) {
            return;
        }
        Instant now = clock.instant();
        Instant prev = lastSent.get(signal.eventType());
        if (prev != null && now.isBefore(prev.plus(THROTTLE))) {
            return;
        }
        lastSent.put(signal.eventType(), now);
        executor.submit(() -> send(to, signal, now));
    }

    private void send(String to, TradingAlertSignal s, Instant at) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            return;
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setTo(to);
            helper.setSubject(subject(s, tradingProperties.getBot().getMode().name()));
            helper.setText("<html><body>"
                + "<p><strong>" + HtmlUtils.htmlEscape(s.eventType()) + "</strong> · " + TIME.format(at) + " KST · "
                + HtmlUtils.htmlEscape(String.valueOf(s.market())) + "</p>"
                + "<p>" + HtmlUtils.htmlEscape(String.valueOf(s.message())) + "</p>"
                + (needsStart(s) ? "<p style='color:#c00;'><strong>신규 매매가 멈춘 상태입니다. "
                    + "https://admin.datedate.site/trading 에서 Start 를 눌러 재개하세요.</strong></p>" : "")
                + "<p style='color:#999;font-size:12px;'>같은 종류는 30분에 한 번만 보냅니다.</p>"
                + "</body></html>", true);
            sender.send(message);
        } catch (Exception e) {
            log.warn("트레이딩 알림 메일 실패 ({}): {}", s.eventType(), e.getMessage());
        }
    }

    static boolean needsStart(TradingAlertSignal s) {
        return "RECOVERY_RESUMED".equals(s.eventType()) || "BOT_STOPPED".equals(s.eventType());
    }

    static String subject(TradingAlertSignal s, String mode) {
        String what = switch (s.eventType()) {
            case "RECOVERY_RESUMED" -> "재시작 — 보호 모드, Start 필요";
            case "BOT_STOPPED" -> "봇 정지됨";
            case "BOT_AUTO_STARTED" -> "재시작 후 자동 가동";
            default -> s.eventType();
        };
        return "[Coin Bot " + mode + "][" + s.level() + "] " + what;
    }
}
