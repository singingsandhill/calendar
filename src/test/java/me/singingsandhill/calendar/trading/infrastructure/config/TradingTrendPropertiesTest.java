package me.singingsandhill.calendar.trading.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 운영 yaml 의 BTC 일봉 추세 설정 (ADR trading/strategy/0012) — 기본값만으로는 실주문이 나가지 않아야 한다. */
class TradingTrendPropertiesTest {

    /** 개발 PC·서버의 환경변수에 흔들리지 않도록 application.yaml 만 읽는다. */
    private static TradingProperties yaml() throws Exception {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().forEach(s -> env.getPropertySources().remove(s.getName()));
        new YamlPropertySourceLoader().load("app", new ClassPathResource("application.yaml"))
            .forEach(env.getPropertySources()::addLast);
        return Binder.get(env).bind("trading", TradingProperties.class).get();
    }

    @Test
    void yamlRunsBtcDailyTrendInPaperWithoutLiveApproval() throws Exception {
        TradingProperties props = yaml();

        assertThat(props.getBot().getMarket()).isEqualTo("KRW-BTC");
        assertThat(props.getBot().getStrategy()).isEqualTo(TradingProperties.Bot.Strategy.DAILY_TREND);
        assertThat(props.getBot().getMode()).isEqualTo(TradingProperties.Bot.Mode.PAPER);
        assertThat(props.getBot().getPaperSlippage()).isEqualTo(0.0005);
        assertThat(props.getRisk().getTakerFeeRate()).isEqualTo(0.0004);
        assertThat(props.getTrend().getMaDays()).isEqualTo(List.of(20, 30, 40, 50, 60));
        assertThat(props.getTrend().getHysteresisPct()).isEqualTo(0.01);
        assertThat(props.getTrend().getMaxExposure()).isEqualTo(0.8);
        assertThat(props.getTrend().isLiveApproved()).isFalse();
    }

    @Test
    void invalidTrendSettingsFailFast() {
        TradingProperties props = new TradingProperties();
        props.getTrend().setMaDays(List.of());
        assertThatThrownBy(props::validateConfiguration).isInstanceOf(IllegalStateException.class);

        TradingProperties over = new TradingProperties();
        over.getTrend().setMaxExposure(1.2);
        assertThatThrownBy(over::validateConfiguration).isInstanceOf(IllegalStateException.class);
    }
}
