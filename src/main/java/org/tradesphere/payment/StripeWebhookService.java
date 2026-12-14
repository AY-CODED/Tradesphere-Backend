package org.tradesphere.payment;

import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.model.Account;
import com.stripe.model.Charge;
import com.stripe.model.Event;
import com.stripe.model.PaymentIntent;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import org.springframework.stereotype.Service;

@Service
public class StripeWebhookService {
    private final StripeProperties properties;
    private final StripePaymentService paymentService;
    private final StripeConnectService connectService;

    public StripeWebhookService(
            StripeProperties properties,
            StripePaymentService paymentService,
            StripeConnectService connectService
    ) {
        this.properties = properties;
        this.paymentService = paymentService;
        this.connectService = connectService;
    }

    public void handlePayload(String payload, String signature)
            throws SignatureVerificationException, StripeException {
        Event event = Webhook.constructEvent(
                payload,
                signature,
                properties.webhookSecret()
        );
        handleEvent(event);
    }

    public void handleEvent(Event event) throws StripeException {
        switch (event.getType()) {
            case "checkout.session.completed" -> {
                Session session = (Session) deserialize(event);
                paymentService.handleCheckoutCompleted(session);
            }
            case "payment_intent.payment_failed" -> {
                PaymentIntent paymentIntent = (PaymentIntent) deserialize(event);
                paymentService.handlePaymentFailed(
                        paymentIntent.getId(),
                        paymentIntent.getMetadata() != null
                                ? paymentIntent.getMetadata().get("order_id")
                                : null
                );
            }
            case "charge.refunded" -> {
                Charge charge = (Charge) deserialize(event);
                String refundId = charge.getRefunds() != null
                        && charge.getRefunds().getData() != null
                        && !charge.getRefunds().getData().isEmpty()
                        ? charge.getRefunds().getData().get(0).getId()
                        : null;
                paymentService.handleChargeRefunded(charge.getId(), refundId);
            }
            case "account.updated" -> {
                Account account = (Account) deserialize(event);
                connectService.handleAccountUpdated(account);
            }
            default -> {
                // Ignore events not relevant to KuroMart.
            }
        }
    }

    private StripeObject deserialize(Event event) {
        try {
            return event.getDataObjectDeserializer().deserializeUnsafe();
        } catch (EventDataObjectDeserializationException exception) {
            throw new IllegalStateException(
                    "Unable to deserialize Stripe webhook object.",
                    exception
            );
        }
    }
}
