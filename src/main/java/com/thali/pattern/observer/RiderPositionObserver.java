package com.thali.pattern.observer;

import com.thali.dto.RiderPosition;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Design pattern: Observer (fifth observer). Pushes every move of the rider to the customer's map over the WebSocket topic
 * {@code /topic/orders/{id}/rider}. It has its own topic because a position arrives every few seconds and, unlike a status
 * change, is no reason to load the whole order again. Who may listen is decided by WebSocketAuthInterceptor.
 */
@Component
public class RiderPositionObserver {

    private final SimpMessagingTemplate messaging;

    public RiderPositionObserver(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRiderMoved(RiderMovedEvent event) {
        messaging.convertAndSend(OrderWebSocketObserver.TOPIC_PREFIX + event.orderId() + "/rider",
            new RiderPosition(event.latitude(), event.longitude(), event.at()));
    }
}
