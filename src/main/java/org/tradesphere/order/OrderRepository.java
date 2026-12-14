package org.tradesphere.order;

import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends MongoRepository<Order, String> {
    List<Order> findByBuyerId(String buyerId);
    List<Order> findByItemsVendorId(String vendorId);
    Optional<Order> findByCheckoutSessionId(String checkoutSessionId);
    Optional<Order> findByPaymentIntentId(String paymentIntentId);
    Optional<Order> findByChargeId(String chargeId);
}