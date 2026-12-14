package org.tradesphere.payment;

import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.model.Transfer;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.TransferCreateParams;
import com.stripe.param.checkout.SessionCreateParams;
import org.springframework.stereotype.Service;
import org.tradesphere.order.Order;
import org.tradesphere.order.OrderItem;
import org.tradesphere.order.OrderRepository;
import org.tradesphere.order.OrderService;
import org.tradesphere.user.User;
import org.tradesphere.user.UserRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class StripePaymentService {
    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final PaymentRepository paymentRepository;
    private final UserRepository userRepository;
    private final CommissionService commissionService;

    public StripePaymentService(
            OrderRepository orderRepository,
            OrderService orderService,
            PaymentRepository paymentRepository,
            UserRepository userRepository,
            CommissionService commissionService
    ) {
        this.orderRepository = orderRepository;
        this.orderService = orderService;
        this.paymentRepository = paymentRepository;
        this.userRepository = userRepository;
        this.commissionService = commissionService;
    }

    public Session createCheckoutSession(
            Order order,
            String customerEmail,
            String frontendUrl
    ) throws StripeException {
        SessionCreateParams.Builder builder = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                .setCurrency("cad")
                .setCustomerEmail(customerEmail)
                .setSuccessUrl(frontendUrl + "/payment-success?order_id=" + order.getId())
                .setCancelUrl(frontendUrl + "/payment-cancelled?order_id=" + order.getId())
                .putMetadata("order_id", order.getId())
                .setPaymentIntentData(
                        SessionCreateParams.PaymentIntentData.builder()
                                .putMetadata("order_id", order.getId())
                                .build()
                );

        for (OrderItem item : order.getItems()) {
            SessionCreateParams.LineItem.PriceData.ProductData productData =
                    SessionCreateParams.LineItem.PriceData.ProductData.builder()
                            .setName(item.getProductName())
                            .build();
            SessionCreateParams.LineItem.PriceData priceData =
                    SessionCreateParams.LineItem.PriceData.builder()
                            .setCurrency("cad")
                            .setUnitAmount(toCents(item.getPrice()))
                            .setProductData(productData)
                            .build();
            builder.addLineItem(
                    SessionCreateParams.LineItem.builder()
                            .setQuantity(item.getQuantity().longValue())
                            .setPriceData(priceData)
                            .build()
            );
        }

        SessionCreateParams.LineItem.PriceData deliveryPriceData =
                SessionCreateParams.LineItem.PriceData.builder()
                        .setCurrency("cad")
                        .setUnitAmount(toCents(order.getDeliveryFee()))
                        .setProductData(
                                SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                        .setName("Local delivery")
                                        .build()
                        )
                        .build();
        builder.addLineItem(
                SessionCreateParams.LineItem.builder()
                        .setQuantity(1L)
                        .setPriceData(deliveryPriceData)
                        .build()
        );

        SessionCreateParams.LineItem.PriceData taxPriceData =
                SessionCreateParams.LineItem.PriceData.builder()
                        .setCurrency("cad")
                        .setUnitAmount(toCents(order.getTax()))
                        .setProductData(
                                SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                        .setName("Tax")
                                        .build()
                        )
                        .build();
        builder.addLineItem(
                SessionCreateParams.LineItem.builder()
                        .setQuantity(1L)
                        .setPriceData(taxPriceData)
                        .build()
        );

        return Session.create(builder.build());
    }

    public void handleCheckoutCompleted(Session session) throws StripeException {
        String orderId = session.getMetadata().get("order_id");
        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("Checkout session metadata is missing order_id.");
        }

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));
        String paymentIntentId = session.getPaymentIntent();
        String chargeId = resolveChargeId(paymentIntentId);

        orderService.markPaidHeld(
                orderId,
                session.getId(),
                paymentIntentId,
                chargeId
        );

        paymentRepository.findByCheckoutSessionId(session.getId())
                .orElseGet(() -> paymentRepository.save(
                        Payment.builder()
                                .orderId(orderId)
                                .checkoutSessionId(session.getId())
                                .paymentIntentId(paymentIntentId)
                                .chargeId(chargeId)
                                .buyerId(order.getBuyerId())
                                .buyerName(order.getBuyerName())
                                .vendorIds(
                                        order.getItems().stream()
                                                .map(OrderItem::getVendorId)
                                                .filter(id -> id != null && !id.isBlank())
                                                .distinct()
                                                .toList()
                                )
                                .amount(order.getTotalAmount())
                                .amountCents(order.getTotalAmountCents())
                                .paymentMethod("card")
                                .transactionReference(chargeId)
                                .status(Payment.PaymentStatus.PAID_HELD)
                                .processedAt(Instant.now())
                                .build()
                ));
    }

    public void handlePaymentFailed(String paymentIntentId, String orderId) {
        Optional<Order> orderOptional = orderId != null && !orderId.isBlank()
                ? orderRepository.findById(orderId)
                : orderRepository.findByPaymentIntentId(paymentIntentId);
        orderOptional.ifPresent(order -> paymentRepository.findByOrderId(order.getId())
                        .ifPresent(payment -> {
                            payment.setStatus(Payment.PaymentStatus.FAILED);
                            paymentRepository.save(payment);
                        }));
    }

    public void handleChargeRefunded(String chargeId, String refundId) {
        orderRepository.findByChargeId(chargeId)
                .ifPresent(order -> orderService.markRefunded(order.getId(), refundId));
    }

    public Order acceptOrder(String orderId) throws StripeException {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));

        if (order.getStatus() == Order.OrderStatus.OUT_FOR_DELIVERY) {
            order = orderService.markAccepted(orderId);
        } else if (order.getStatus() != Order.OrderStatus.ACCEPTED) {
            throw new IllegalStateException(
                    "Order must be OUT_FOR_DELIVERY before acceptance."
            );
        }

        if (order.getChargeId() == null || order.getChargeId().isBlank()) {
            throw new IllegalStateException("Paid order is missing its Stripe charge.");
        }
        if (order.getTransferIds() == null) {
            order.setTransferIds(new HashMap<>());
        }

        Map<String, Long> vendorSubtotals = vendorSubtotals(order);
        for (Map.Entry<String, Long> entry : vendorSubtotals.entrySet()) {
            String vendorId = entry.getKey();
            if (order.getTransferIds().containsKey(vendorId)) {
                continue;
            }

            User seller = userRepository.findById(vendorId)
                    .orElseThrow(() -> new IllegalArgumentException("Seller not found: " + vendorId));
            if (seller.getStripeAccountId() == null || seller.getStripeAccountId().isBlank()) {
                throw new IllegalStateException("Seller has not connected Stripe payouts.");
            }

            CommissionService.Commission commission = commissionService.calculate(
                    entry.getValue(),
                    seller.getCreatedAt(),
                    Instant.now()
            );

            TransferCreateParams params = TransferCreateParams.builder()
                    .setAmount(commission.sellerShareCents())
                    .setCurrency("cad")
                    .setDestination(seller.getStripeAccountId())
                    .setSourceTransaction(order.getChargeId())
                    .putMetadata("order_id", orderId)
                    .putMetadata("seller_id", vendorId)
                    .build();
            RequestOptions requestOptions = RequestOptions.builder()
                    .setIdempotencyKey("order_accept_" + orderId + "_" + vendorId)
                    .build();

            Transfer transfer = Transfer.create(params, requestOptions);
            order = orderService.saveTransferId(orderId, vendorId, transfer.getId());
        }

        if (order.getTransferIds().size() < vendorSubtotals.size()) {
            throw new IllegalStateException("Not all seller transfers were completed.");
        }

        order = orderService.markSellerPaid(orderId);
        paymentRepository.findByOrderId(orderId).ifPresent(payment -> {
            payment.setStatus(Payment.PaymentStatus.SELLER_PAID);
            paymentRepository.save(payment);
        });
        return order;
    }

    public Order refuseOrder(String orderId) throws StripeException {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + orderId));

        if (order.getStatus() == Order.OrderStatus.OUT_FOR_DELIVERY) {
            order = orderService.markRefused(orderId);
        } else if (order.getStatus() != Order.OrderStatus.REFUSED
                && order.getStatus() != Order.OrderStatus.REFUNDED) {
            throw new IllegalStateException(
                    "Order must be OUT_FOR_DELIVERY before refusal."
            );
        }

        if (order.getStatus() == Order.OrderStatus.REFUNDED) {
            return order;
        }
        if (order.getRefundId() == null || order.getRefundId().isBlank()) {
            if (order.getPaymentIntentId() == null || order.getPaymentIntentId().isBlank()) {
                throw new IllegalStateException("Paid order is missing its Stripe payment intent.");
            }
            RefundCreateParams params = RefundCreateParams.builder()
                    .setPaymentIntent(order.getPaymentIntentId())
                    .putMetadata("order_id", orderId)
                    .build();
            RequestOptions requestOptions = RequestOptions.builder()
                    .setIdempotencyKey("order_refund_" + orderId)
                    .build();
            Refund refund = Refund.create(params, requestOptions);
            order = orderService.saveRefundId(orderId, refund.getId());
        }

        order = orderService.markRefunded(orderId, order.getRefundId());
        paymentRepository.findByOrderId(orderId).ifPresent(payment -> {
            payment.setStatus(Payment.PaymentStatus.REFUNDED);
            paymentRepository.save(payment);
        });
        return order;
    }

    private String resolveChargeId(String paymentIntentId) throws StripeException {
        if (paymentIntentId == null || paymentIntentId.isBlank()) {
            throw new IllegalArgumentException("Checkout session is missing payment_intent.");
        }
        PaymentIntent paymentIntent = PaymentIntent.retrieve(paymentIntentId);
        String chargeId = paymentIntent.getLatestCharge();
        if (chargeId == null || chargeId.isBlank()) {
            throw new IllegalStateException("Payment intent is missing a charge.");
        }
        return chargeId;
    }

    private Map<String, Long> vendorSubtotals(Order order) {
        Map<String, Long> subtotals = new HashMap<>();
        for (OrderItem item : order.getItems()) {
            subtotals.merge(
                    item.getVendorId(),
                    toCents(item.getPrice()) * item.getQuantity(),
                    Long::sum
            );
        }
        return subtotals;
    }

    private long toCents(BigDecimal amount) {
        return amount.movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    public List<Payment> getPaymentsByVendor(String vendorId) {
        return paymentRepository.findByVendorIdsContainingOrderByProcessedAtDesc(vendorId);
    }

    public List<Payment> getPaymentsByBuyer(String buyerId) {
        return paymentRepository.findByBuyerIdOrderByProcessedAtDesc(buyerId);
    }

    public Payment getPaymentByOrder(String orderId) {
        return paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Payment not found for order: " + orderId));
    }
}
