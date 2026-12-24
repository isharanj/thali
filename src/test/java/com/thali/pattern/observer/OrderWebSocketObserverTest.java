package com.thali.pattern.observer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import com.thali.dto.OrderStatusUpdate;
import com.thali.model.OrderStatus;
import com.thali.model.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@ExtendWith(MockitoExtension.class)
class OrderWebSocketObserverTest {

    @Mock SimpMessagingTemplate messaging;

    @Test
    void everyStatusChangeIsPushedToThatOrdersTopic() {
        OrderWebSocketObserver observer = new OrderWebSocketObserver(messaging);

        observer.onOrderStatusChanged(new OrderStatusChangedEvent(42L, OrderStatus.PLACED, OrderStatus.ACCEPTED, Role.RESTAURANT_OWNER,
            "Spice Hub", "asha@example.com", "owner@example.com"));

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(messaging).convertAndSend(org.mockito.ArgumentMatchers.eq("/topic/orders/42"), payload.capture());
        OrderStatusUpdate update = (OrderStatusUpdate) payload.getValue();
        assertThat(update.orderId()).isEqualTo(42L);
        assertThat(update.status()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(update.previousStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(update.at()).isNotNull();
    }

    @Test
    void theMessageCarriesNoPersonalData() {
        // the page re-fetches the order over the authenticated REST API; the push only says "something changed"
        assertThat(OrderStatusUpdate.class.getRecordComponents()).extracting("name")
            .containsExactly("orderId", "status", "previousStatus", "at");
    }

    @Test
    void thePushHappensOnlyAfterTheTransactionCommits() throws NoSuchMethodException {
        TransactionalEventListener listener = OrderWebSocketObserver.class
            .getMethod("onOrderStatusChanged", OrderStatusChangedEvent.class).getAnnotation(TransactionalEventListener.class);

        assertThat(listener).isNotNull();
        assertThat(listener.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
    }
}
