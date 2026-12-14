package org.tradesphere.order;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

@Component
public class OrderStateMachine {
    private static final Map<Order.OrderStatus, Set<Order.OrderStatus>> ALLOWED_TRANSITIONS = Map.of(
            Order.OrderStatus.PENDING_PAYMENT, Set.of(Order.OrderStatus.PAID_HELD),
            Order.OrderStatus.PAID_HELD, Set.of(Order.OrderStatus.PHOTO_PROOF_RECEIVED),
            Order.OrderStatus.PHOTO_PROOF_RECEIVED, Set.of(Order.OrderStatus.OUT_FOR_DELIVERY),
            Order.OrderStatus.OUT_FOR_DELIVERY, Set.of(Order.OrderStatus.ACCEPTED, Order.OrderStatus.REFUSED),
            Order.OrderStatus.ACCEPTED, Set.of(Order.OrderStatus.SELLER_PAID),
            Order.OrderStatus.REFUSED, Set.of(Order.OrderStatus.REFUNDED),
            Order.OrderStatus.REFUNDED, Set.of(),
            Order.OrderStatus.SELLER_PAID, Set.of()
    );

    public boolean canTransition(Order.OrderStatus from, Order.OrderStatus to) {
        return ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    public void requireTransition(Order.OrderStatus from, Order.OrderStatus to) {
        if (!canTransition(from, to)) {
            throw new IllegalStateException(
                    "Invalid order state transition: " + from + " -> " + to
            );
        }
    }
}
