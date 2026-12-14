package org.tradesphere.payment;

import com.stripe.model.Account;
import com.stripe.model.Charge;
import com.stripe.model.PaymentIntent;
import com.stripe.model.checkout.Session;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class StripeWebhookServiceTest {
    private static final String WEBHOOK_SECRET = "whsec_test";

    private final StripePaymentService paymentService = mock(StripePaymentService.class);
    private final StripeConnectService connectService = mock(StripeConnectService.class);
    private final StripeWebhookService service = new StripeWebhookService(
            new StripeProperties("sk_test", WEBHOOK_SECRET, "pk_test"),
            paymentService,
            connectService
    );

    @Test
    void handlesCheckoutSessionCompletedPayload() throws Exception {
        String payload = """
                {
                  "id":"evt_checkout",
                  "object":"event",
                  "api_version":"2025-09-30.clover",
                  "created":1760000000,
                  "data":{"object":{
                    "id":"cs_test",
                    "object":"checkout.session",
                    "metadata":{"order_id":"order-1"},
                    "payment_intent":"pi_test"
                  }},
                  "livemode":false,
                  "pending_webhooks":1,
                  "request":{"id":null,"idempotency_key":null},
                  "type":"checkout.session.completed"
                }
                """;

        service.handlePayload(payload, signature(payload));

        ArgumentCaptor<Session> captor = ArgumentCaptor.forClass(Session.class);
        verify(paymentService).handleCheckoutCompleted(captor.capture());
        assertEquals("cs_test", captor.getValue().getId());
        assertEquals("order-1", captor.getValue().getMetadata().get("order_id"));
    }

    @Test
    void handlesPaymentFailedPayload() throws Exception {
        String payload = """
                {
                  "id":"evt_failed",
                  "object":"event",
                  "api_version":"2025-09-30.clover",
                  "created":1760000000,
                  "data":{"object":{
                    "id":"pi_failed",
                    "object":"payment_intent",
                    "amount":1000,
                    "currency":"cad",
                    "metadata":{"order_id":"order-1"}
                  }},
                  "livemode":false,
                  "pending_webhooks":1,
                  "request":{"id":null,"idempotency_key":null},
                  "type":"payment_intent.payment_failed"
                }
                """;

        service.handlePayload(payload, signature(payload));

        verify(paymentService).handlePaymentFailed("pi_failed", "order-1");
    }

    @Test
    void handlesChargeRefundedPayload() throws Exception {
        String payload = """
                {
                  "id":"evt_refund",
                  "object":"event",
                  "api_version":"2025-09-30.clover",
                  "created":1760000000,
                  "data":{"object":{
                    "id":"ch_test",
                    "object":"charge",
                    "refunds":{
                      "object":"list",
                      "data":[{"id":"re_test","object":"refund"}]
                    }
                  }},
                  "livemode":false,
                  "pending_webhooks":1,
                  "request":{"id":null,"idempotency_key":null},
                  "type":"charge.refunded"
                }
                """;

        service.handlePayload(payload, signature(payload));

        verify(paymentService).handleChargeRefunded("ch_test", "re_test");
    }

    @Test
    void handlesAccountUpdatedPayload() throws Exception {
        String payload = """
                {
                  "id":"evt_account",
                  "object":"event",
                  "api_version":"2025-09-30.clover",
                  "created":1760000000,
                  "data":{"object":{
                    "id":"acct_test",
                    "object":"account",
                    "charges_enabled":true,
                    "payouts_enabled":true,
                    "details_submitted":true
                  }},
                  "livemode":false,
                  "pending_webhooks":1,
                  "request":{"id":null,"idempotency_key":null},
                  "type":"account.updated"
                }
                """;

        service.handlePayload(payload, signature(payload));

        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(connectService).handleAccountUpdated(captor.capture());
        assertEquals("acct_test", captor.getValue().getId());
    }

    private String signature(String payload) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(
                WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        ));
        String digest = bytesToHex(
                mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8))
        );
        return "t=" + timestamp + ",v1=" + digest;
    }

    private String bytesToHex(byte[] bytes) {
        StringBuilder result = new StringBuilder();
        for (byte value : bytes) {
            result.append(String.format("%02x", value));
        }
        return result.toString();
    }
}
