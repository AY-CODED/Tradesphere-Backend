package org.tradesphere.order;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderStateMachineTest {
    private final OrderStateMachine stateMachine = new OrderStateMachine();

    @Test
    void allowsTheBuyerProtectionFlow() {
        assertTrue(stateMachine.canTransition(
                Order.OrderStatus.PENDING_PAYMENT,
                Order.OrderStatus.PAID_HELD
        ));
        assertTrue(stateMachine.canTransition(
                Order.OrderStatus.PAID_HELD,
                Order.OrderStatus.PHOTO_PROOF_RECEIVED
        ));
        assertTrue(stateMachine.canTransition(
                Order.OrderStatus.PHOTO_PROOF_RECEIVED,
                Order.OrderStatus.OUT_FOR_DELIVERY
        ));
        assertTrue(stateMachine.canTransition(
                Order.OrderStatus.OUT_FOR_DELIVERY,
                Order.OrderStatus.ACCEPTED
        ));
        assertTrue(stateMachine.canTransition(
                Order.OrderStatus.ACCEPTED,
                Order.OrderStatus.SELLER_PAID
        ));
    }

    @Test
    void rejectsInvalidTransitions() {
        assertFalse(stateMachine.canTransition(
                Order.OrderStatus.PENDING_PAYMENT,
                Order.OrderStatus.SELLER_PAID
        ));
        assertThrows(IllegalStateException.class, () ->
                stateMachine.requireTransition(
                        Order.OrderStatus.PENDING_PAYMENT,
                        Order.OrderStatus.REFUNDED
                )
        );
    }
}
