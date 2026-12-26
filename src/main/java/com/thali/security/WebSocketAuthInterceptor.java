package com.thali.security;

import com.thali.service.OrderTopicAccessService;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

/**
 * Security for the WebSocket, which the normal HTTP rules do not cover once the connection is open:
 * <ul>
 *   <li>CONNECT must carry a valid JWT in the STOMP "Authorization" header (browsers cannot set headers on the
 *       WebSocket handshake itself, so the token travels inside the first STOMP frame).</li>
 *   <li>SUBSCRIBE is allowed only to {@code /topic/orders/{id}} of an order the user may see, and to
 *       {@code /topic/orders/{id}/rider} (the rider's position) for the customer of that order.</li>
 *   <li>SEND is refused: the server pushes, clients only listen.</li>
 * </ul>
 * A refused frame makes the server answer with a STOMP ERROR and close the connection.
 */
@Component
public class WebSocketAuthInterceptor implements ChannelInterceptor {

    private static final Pattern ORDER_TOPIC = Pattern.compile("^/topic/orders/(\\d{1,18})(/rider)?$");
    private static final String BEARER = "Bearer ";

    private final JwtService jwtService;
    private final OrderTopicAccessService accessService;

    public WebSocketAuthInterceptor(JwtService jwtService, OrderTopicAccessService accessService) {
        this.jwtService = jwtService;
        this.accessService = accessService;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            accessor = StompHeaderAccessor.wrap(message);
        }
        StompCommand command = accessor.getCommand();
        if (command == StompCommand.CONNECT) {
            authenticate(accessor);
        } else if (command == StompCommand.SUBSCRIBE) {
            authorizeSubscription(accessor);
        } else if (command == StompCommand.SEND) {
            throw new MessageDeliveryException("Clients may not send messages");
        }
        return message;
    }

    private void authenticate(StompHeaderAccessor accessor) {
        String header = accessor.getFirstNativeHeader("Authorization");
        if (header == null || !header.startsWith(BEARER)) {
            throw new MessageDeliveryException("Authentication required");
        }
        JwtService.ParsedToken token = jwtService.parse(header.substring(BEARER.length()).trim())
            .orElseThrow(() -> new MessageDeliveryException("Invalid or expired token"));
        accessor.setUser(new UsernamePasswordAuthenticationToken(
            token.email(), null, List.of(new SimpleGrantedAuthority("ROLE_" + token.role().name()))));
    }

    private void authorizeSubscription(StompHeaderAccessor accessor) {
        if (accessor.getUser() == null) {
            throw new MessageDeliveryException("Authentication required");
        }
        String destination = accessor.getDestination();
        Matcher topic = destination == null ? null : ORDER_TOPIC.matcher(destination);
        if (topic == null || !topic.matches()) {
            throw new MessageDeliveryException("Subscription not allowed");
        }
        String email = accessor.getUser().getName();
        long orderId = Long.parseLong(topic.group(1));
        boolean allowed = topic.group(2) == null ? accessService.canWatch(email, orderId) : accessService.canFollowRider(email, orderId);
        if (!allowed) {
            throw new MessageDeliveryException("Subscription not allowed");
        }
    }
}
