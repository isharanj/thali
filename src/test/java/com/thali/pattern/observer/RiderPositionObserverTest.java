package com.thali.pattern.observer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.thali.dto.RiderPosition;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

class RiderPositionObserverTest {

    @Test
    void aMoveIsPushedToTheRiderTopicOfThatOrder() {
        SimpMessagingTemplate messaging = mock(SimpMessagingTemplate.class);
        LocalDateTime at = LocalDateTime.of(2026, 12, 26, 12, 30);
        BigDecimal latitude = new BigDecimal("18.5204");
        BigDecimal longitude = new BigDecimal("73.8567");

        new RiderPositionObserver(messaging).onRiderMoved(new RiderMovedEvent(42L, latitude, longitude, at));

        verify(messaging).convertAndSend("/topic/orders/42/rider", new RiderPosition(latitude, longitude, at));
    }

    @Test
    void thePushHappensOnlyAfterTheTransactionCommits() throws NoSuchMethodException {
        TransactionalEventListener listener = RiderPositionObserver.class
            .getMethod("onRiderMoved", RiderMovedEvent.class).getAnnotation(TransactionalEventListener.class);

        assertThat(listener.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
    }
}
