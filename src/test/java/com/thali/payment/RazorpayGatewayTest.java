package com.thali.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.thali.exception.PaymentGatewayException;
import com.thali.exception.PaymentsNotConfiguredException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Razorpay's REST API is replaced by a mock server: we check exactly what we send and how we react to answers. */
class RazorpayGatewayTest {

    private static final String BASE = "https://api.razorpay.com/v1";
    private static final RazorpayProperties KEYS = new RazorpayProperties("rzp_test_key", "super_secret_value", "hook", BASE);
    private static final String EXPECTED_AUTH =
        "Basic " + Base64.getEncoder().encodeToString("rzp_test_key:super_secret_value".getBytes(StandardCharsets.UTF_8));

    private MockRestServiceServer server;
    private RazorpayGateway gateway;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        gateway = new RazorpayGateway(builder.build(), KEYS);
    }

    // ---- create order ----

    @Test
    void createOrderSendsAmountInPaiseInrAndReceiptWithBasicAuth() {
        server.expect(requestTo(BASE + "/orders"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", EXPECTED_AUTH))
            .andExpect(jsonPath("$.amount").value(45150))
            .andExpect(jsonPath("$.currency").value("INR"))
            .andExpect(jsonPath("$.receipt").value("order_42"))
            .andRespond(withSuccess("{\"id\":\"order_Abc123\",\"entity\":\"order\",\"status\":\"created\"}", MediaType.APPLICATION_JSON));

        GatewayOrder order = gateway.createOrder(45150, "order_42");

        assertThat(order.id()).isEqualTo("order_Abc123");
        server.verify();
    }

    @Test
    void createOrderFailsCleanlyWhenRazorpayAnswersWithAnError() {
        server.expect(requestTo(BASE + "/orders"))
            .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"description\":\"internal detail about key rzp_test_key\"}}"));

        assertThatThrownBy(() -> gateway.createOrder(100, "order_1"))
            .isInstanceOf(PaymentGatewayException.class)
            .hasMessage("The payment provider could not process the request")   // safe to show
            .hasMessageNotContaining("internal detail")
            .hasMessageNotContaining("super_secret_value");
    }

    @Test
    void createOrderFailsCleanlyOnAServerError() {
        server.expect(requestTo(BASE + "/orders")).andRespond(withServerError());

        assertThatThrownBy(() -> gateway.createOrder(100, "order_1")).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    void createOrderFailsCleanlyWhenRazorpayCannotBeReached() {
        server.expect(requestTo(BASE + "/orders")).andRespond(withException(new IOException("connection reset")));

        assertThatThrownBy(() -> gateway.createOrder(100, "order_1"))
            .isInstanceOf(PaymentGatewayException.class)
            .hasCauseInstanceOf(RuntimeException.class);
    }

    @Test
    void createOrderRejectsAnAnswerWithoutAnId() {
        server.expect(requestTo(BASE + "/orders")).andRespond(withSuccess("{\"entity\":\"order\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.createOrder(100, "order_1"))
            .isInstanceOf(PaymentGatewayException.class)
            .hasMessageContaining("'id'");
    }

    @Test
    void createOrderRejectsAnEmptyAnswer() {
        server.expect(requestTo(BASE + "/orders")).andRespond(withSuccess());

        assertThatThrownBy(() -> gateway.createOrder(100, "order_1")).isInstanceOf(PaymentGatewayException.class);
    }

    // ---- refund ----

    @Test
    void refundPostsTheExactAmountToThePaymentsRefundEndpoint() {
        server.expect(requestTo(BASE + "/payments/pay_Xyz/refund"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", EXPECTED_AUTH))
            .andExpect(jsonPath("$.amount").value(45150))
            .andExpect(jsonPath("$.receipt").value("refund_order_42"))
            .andRespond(withSuccess("{\"id\":\"rfnd_Def456\",\"entity\":\"refund\",\"status\":\"processed\"}", MediaType.APPLICATION_JSON));

        GatewayRefund refund = gateway.refund("pay_Xyz", 45150, "refund_order_42");

        assertThat(refund.id()).isEqualTo("rfnd_Def456");
        assertThat(refund.status()).isEqualTo("processed");
        server.verify();
    }

    @Test
    void refundWithoutAStatusInTheAnswerStillWorks() {
        server.expect(requestTo(BASE + "/payments/pay_Xyz/refund"))
            .andRespond(withSuccess("{\"id\":\"rfnd_1\"}", MediaType.APPLICATION_JSON));

        assertThat(gateway.refund("pay_Xyz", 100, "r").status()).isNull();
    }

    @Test
    void refundFailureBecomesAGatewayException() {
        server.expect(requestTo(BASE + "/payments/pay_Xyz/refund")).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> gateway.refund("pay_Xyz", 100, "r"))
            .isInstanceOf(PaymentGatewayException.class)
            .hasMessage("The payment provider could not process the request");
    }

    // ---- no keys ----

    @Test
    void withoutKeysNothingIsSentAndTheErrorSaysPaymentsAreNotConfigured() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        MockRestServiceServer noCallsExpected = MockRestServiceServer.bindTo(builder).build();
        RazorpayGateway unconfigured = new RazorpayGateway(builder.build(), new RazorpayProperties("", "", "", BASE));

        assertThatThrownBy(() -> unconfigured.createOrder(100, "order_1")).isInstanceOf(PaymentsNotConfiguredException.class);
        assertThatThrownBy(() -> unconfigured.refund("pay_1", 100, "r")).isInstanceOf(PaymentsNotConfiguredException.class);
        noCallsExpected.verify(); // no expectations were set, and no request arrived
    }

    @Test
    void aKeyIdWithoutASecretCountsAsNotConfigured() {
        assertThat(new RazorpayProperties("rzp_test_key", "", "", BASE).isConfigured()).isFalse();
        assertThat(new RazorpayProperties("", "secret", "", BASE).isConfigured()).isFalse();
        assertThat(KEYS.isConfigured()).isTrue();
    }

    @Test
    void theRequestBodyIsJsonWithTheFieldsRazorpayExpects() {
        server.expect(requestTo(BASE + "/orders"))
            .andExpect(header("Content-Type", "application/json"))
            .andExpect(content().string(org.hamcrest.Matchers.allOf(
                org.hamcrest.Matchers.containsString("\"amount\":100"),
                org.hamcrest.Matchers.containsString("\"currency\":\"INR\""),
                org.hamcrest.Matchers.containsString("\"receipt\":\"order_7\""))))
            .andRespond(withSuccess("{\"id\":\"order_1\"}", MediaType.APPLICATION_JSON));

        gateway.createOrder(100, "order_7");

        server.verify();
    }
}
