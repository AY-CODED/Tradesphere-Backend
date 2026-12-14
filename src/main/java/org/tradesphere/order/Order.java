// src/main/java/org/tradesphere/order/Order.java
package org.tradesphere.order;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Document(collection = "orders")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Order {
    @Id
    private String id;

    @Indexed
    private String buyerId;

    private String buyerName;

    private String shippingAddress;

    private String deliveryMethod;

    private String paymentMethod;

    private BigDecimal subtotal;

    private BigDecimal deliveryFee;

    private BigDecimal tax;

    private BigDecimal totalAmount;

    @Builder.Default
    private OrderStatus status = OrderStatus.PENDING_PAYMENT;

    @Builder.Default
    private Instant createdAt = Instant.now();

    @Builder.Default
    private List<OrderItem> items = new ArrayList<>();

    private String photoProofUrl;

    private String checkoutSessionId;

    private String paymentIntentId;

    private String chargeId;

    private String refundId;

    @Builder.Default
    private Map<String, String> transferIds = new HashMap<>();

    private long totalAmountCents;

    public enum OrderStatus {
        PENDING_PAYMENT,
        PAID_HELD,
        PHOTO_PROOF_RECEIVED,
        OUT_FOR_DELIVERY,
        ACCEPTED,
        REFUSED,
        REFUNDED,
        SELLER_PAID
    }
}