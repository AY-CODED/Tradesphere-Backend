package org.tradesphere.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StripeProperties {
    private final String secretKey;
    private final String webhookSecret;
    private final String publishableKey;

    public StripeProperties(
            @Value("${stripe.secret-key:}") String secretKey,
            @Value("${stripe.webhook-secret:}") String webhookSecret,
            @Value("${stripe.publishable-key:}") String publishableKey
    ) {
        this.secretKey = secretKey;
        this.webhookSecret = webhookSecret;
        this.publishableKey = publishableKey;
    }

    public String secretKey() {
        return secretKey;
    }

    public String webhookSecret() {
        return webhookSecret;
    }

    public String publishableKey() {
        return publishableKey;
    }
}
