package com.thali.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.model.Role;
import com.thali.service.OrderTopicAccessService;
import java.security.Principal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.support.MessageHeaderAccessor;

/** The three WebSocket rules: connect only with a valid JWT, listen only to your own orders, never send. */
class WebSocketAuthInterceptorTest {

    private final JwtService jwtService = new JwtService("unit-test-secret-unit-test-secret-1234", 60);
    private final OrderTopicAccessService accessService = mock(OrderTopicAccessService.class);
    private final MessageChannel channel = mock(MessageChannel.class);
    private WebSocketAuthInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new WebSocketAuthInterceptor(jwtService, accessService);
    }

    private static Message<byte[]> frame(StompHeaderAccessor accessor) {
        accessor.setLeaveMutable(true); // like real incoming frames: the interceptor may attach the user
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private static Message<byte[]> connect(String authorizationHeader) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        if (authorizationHeader != null) {
            accessor.setNativeHeader("Authorization", authorizationHeader);
        }
        return frame(accessor);
    }

    private static Message<byte[]> subscribe(String destination, Principal user) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setSubscriptionId("sub-0");
        accessor.setDestination(destination);
        accessor.setUser(user);
        return frame(accessor);
    }

    private static Principal principal(String email) {
        return () -> email;
    }

    // ---- CONNECT ----

    @Test
    void connectWithAValidTokenAttachesTheUserFromTheToken() {
        String token = jwtService.generateToken("asha@example.com", Role.CUSTOMER);
        Message<byte[]> message = connect("Bearer " + token);

        interceptor.preSend(message, channel);

        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        assertThat(accessor.getUser()).isNotNull();
        assertThat(accessor.getUser().getName()).isEqualTo("asha@example.com");
    }

    @Test
    void connectWithoutATokenIsRefused() {
        assertThatThrownBy(() -> interceptor.preSend(connect(null), channel))
            .isInstanceOf(MessageDeliveryException.class)
            .hasMessageContaining("Authentication required");
    }

    @Test
    void connectWithAWrongSchemeIsRefused() {
        String token = jwtService.generateToken("asha@example.com", Role.CUSTOMER);

        assertThatThrownBy(() -> interceptor.preSend(connect("Token " + token), channel)).isInstanceOf(MessageDeliveryException.class);
        assertThatThrownBy(() -> interceptor.preSend(connect(token), channel)).isInstanceOf(MessageDeliveryException.class);
    }

    @Test
    void connectWithAGarbageOrForgedOrExpiredTokenIsRefused() {
        String forged = new JwtService("another-secret-another-secret-another-1", 60).generateToken("asha@example.com", Role.ADMIN);
        String expired = new JwtService("unit-test-secret-unit-test-secret-1234", -1).generateToken("asha@example.com", Role.CUSTOMER);

        for (String bad : new String[] {"not-a-jwt", forged, expired, ""}) {
            assertThatThrownBy(() -> interceptor.preSend(connect("Bearer " + bad), channel))
                .as("token: %s", bad)
                .isInstanceOf(MessageDeliveryException.class);
        }
    }

    // ---- SUBSCRIBE ----

    @Test
    void subscribingToYourOwnOrderIsAllowed() {
        when(accessService.canWatch("asha@example.com", 42L)).thenReturn(true);
        Message<byte[]> message = subscribe("/topic/orders/42", principal("asha@example.com"));

        assertThat(interceptor.preSend(message, channel)).isSameAs(message);
    }

    @Test
    void subscribingToSomeoneElsesOrderIsRefused() {
        when(accessService.canWatch("asha@example.com", 43L)).thenReturn(false);

        assertThatThrownBy(() -> interceptor.preSend(subscribe("/topic/orders/43", principal("asha@example.com")), channel))
            .isInstanceOf(MessageDeliveryException.class)
            .hasMessageContaining("Subscription not allowed");
    }

    @Test
    void theRidersPositionHasItsOwnStricterRule() {
        when(accessService.canWatch("owner@example.com", 42L)).thenReturn(true);           // may follow the order...
        when(accessService.canFollowRider("owner@example.com", 42L)).thenReturn(false);    // ...but not the rider
        when(accessService.canFollowRider("asha@example.com", 42L)).thenReturn(true);
        Message<byte[]> message = subscribe("/topic/orders/42/rider", principal("asha@example.com"));

        assertThat(interceptor.preSend(message, channel)).isSameAs(message);
        assertThatThrownBy(() -> interceptor.preSend(subscribe("/topic/orders/42/rider", principal("owner@example.com")), channel))
            .isInstanceOf(MessageDeliveryException.class);
    }

    @Test
    void subscribingWithoutBeingLoggedInIsRefusedWithoutAskingTheDatabase() {
        assertThatThrownBy(() -> interceptor.preSend(subscribe("/topic/orders/42", null), channel))
            .isInstanceOf(MessageDeliveryException.class);

        verify(accessService, never()).canWatch(anyString(), anyLong());
    }

    @Test
    void onlyOrderTopicsCanBeSubscribedTo() {
        for (String destination : new String[] {"/topic/orders", "/topic/orders/", "/topic/orders/abc", "/topic/orders/42/extra", "/topic/orders/42/rider/x", "/topic/orders/rider",
            "/topic/orders/-1", "/topic/other/42", "/topic/#", "/queue/anything", "/topic/orders/42 ", "/topic/orders/" + "9".repeat(30)}) {
            assertThatThrownBy(() -> interceptor.preSend(subscribe(destination, principal("asha@example.com")), channel))
                .as("destination: %s", destination)
                .isInstanceOf(MessageDeliveryException.class);
        }
        verify(accessService, never()).canWatch(anyString(), anyLong());
        verify(accessService, never()).canFollowRider(anyString(), anyLong());
    }

    @Test
    void aSubscriptionWithoutADestinationIsRefused() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setSubscriptionId("sub-0");
        accessor.setUser(principal("asha@example.com"));

        assertThatThrownBy(() -> interceptor.preSend(frame(accessor), channel)).isInstanceOf(MessageDeliveryException.class);
    }

    // ---- SEND and everything else ----

    @Test
    void clientsCanNeverSendMessages() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SEND);
        accessor.setDestination("/topic/orders/42");
        accessor.setUser(principal("asha@example.com"));

        assertThatThrownBy(() -> interceptor.preSend(frame(accessor), channel))
            .isInstanceOf(MessageDeliveryException.class)
            .hasMessageContaining("may not send");
    }

    @Test
    void otherFramesPassThrough() {
        for (StompCommand command : new StompCommand[] {StompCommand.UNSUBSCRIBE, StompCommand.DISCONNECT}) {
            StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
            accessor.setSubscriptionId("sub-0");
            Message<byte[]> message = frame(accessor);

            assertThat(interceptor.preSend(message, channel)).isSameAs(message);
        }
    }
}
