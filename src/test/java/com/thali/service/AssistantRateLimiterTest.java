package com.thali.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.thali.assistant.AssistantProperties;
import com.thali.exception.AssistantBusyException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AssistantRateLimiterTest {

    private final Clock clock = mock(Clock.class);
    private final AssistantRateLimiter limiter = new AssistantRateLimiter(new AssistantProperties("key", "model", "url", 2, 3), clock);

    @BeforeEach
    void setUp() {
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        timeIs("2026-11-10T12:00:10Z");
    }

    private void timeIs(String instant) {
        when(clock.instant()).thenReturn(Instant.parse(instant));
    }

    @Test
    void eachCustomerHasTheirOwnLimitPerMinute() {
        limiter.countMessage("asha");
        limiter.countMessage("asha");

        assertThatThrownBy(() -> limiter.countMessage("asha")).isInstanceOf(AssistantBusyException.class).hasMessageContaining("wait a minute");
        assertThatCode(() -> limiter.countMessage("ravi")).doesNotThrowAnyException();
    }

    @Test
    void theNextMinuteStartsAgainAndRefusedMessagesDoNotUseUpTheDay() {
        limiter.countMessage("asha");
        limiter.countMessage("asha");
        assertThatThrownBy(() -> limiter.countMessage("asha")).isInstanceOf(AssistantBusyException.class);

        timeIs("2026-11-10T12:01:00Z");
        assertThatCode(() -> limiter.countMessage("asha")).doesNotThrowAnyException();
    }

    @Test
    void everyoneSharesTheDailyLimitUntilTheNextDay() {
        limiter.countMessage("asha");
        limiter.countMessage("ravi");
        limiter.countMessage("meera");

        timeIs("2026-11-10T23:59:59Z");
        assertThatThrownBy(() -> limiter.countMessage("john")).isInstanceOf(AssistantBusyException.class).hasMessageContaining("tomorrow");
        timeIs("2026-11-11T00:00:00Z");
        assertThatCode(() -> limiter.countMessage("john")).doesNotThrowAnyException();
    }
}
