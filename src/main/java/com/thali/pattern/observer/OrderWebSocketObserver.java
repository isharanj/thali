package com.thali.pattern.observer;

import com.thali.dto.OrderStatusUpdate;
import java.time.Instant;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Design pattern: Observer (fourth observer). Pushes every status change to the browsers watching that order over
 * the WebSocket topic {@code /topic/orders/{id}}. Like the others it runs only after the transaction commits, so a
 * rolled-back change is never announced. Who may listen to the topic is decided by WebSocketAuthInterceptor.
 */
@Component
public class OrderWebSocketObserver {

    public static final String TOPIC_PREFIX = "/topic/orders/";

    private final SimpMessagingTemplate messaging;

    public OrderWebSocketObserver(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        messaging.convertAndSend(TOPIC_PREFIX + event.orderId(),
            new OrderStatusUpdate(event.orderId(), event.to(), event.from(), Instant.now()));
    }
}
