// src/main/java/org/tradesphere/order/OrderService.java
package org.tradesphere.order;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.tradesphere.catalog.Product;
import org.tradesphere.catalog.ProductService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
public class OrderService {
    private final OrderRepository orderRepository;
    private final ProductService productService;
    private final ApplicationEventPublisher eventPublisher;
    private final OrderStateMachine stateMachine;

    public OrderService(
            OrderRepository orderRepository,
            ProductService productService,
            ApplicationEventPublisher eventPublisher,
            OrderStateMachine stateMachine
    ) {
        this.orderRepository = orderRepository;
        this.productService = productService;
        this.eventPublisher = eventPublisher;
        this.stateMachine = stateMachine;
    }

    public Order placeOrder(
            String buyerId,
            String buyerName,
            String shippingAddress,
            String deliveryMethod,
            String paymentMethod,
            BigDecimal deliveryFee,
            List<CartItemRequest> items
    ) {
        BigDecimal subtotal = BigDecimal.ZERO;
        Order order = Order.builder()
                .buyerId(buyerId)
                .buyerName(buyerName)
                .shippingAddress(shippingAddress)
                .deliveryMethod(deliveryMethod)
                .paymentMethod(paymentMethod)
                .status(Order.OrderStatus.PENDING_PAYMENT)
                .build();

        for (CartItemRequest itemReq : items) {
            Product product = productService.getById(itemReq.productId());

            BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(itemReq.quantity()));
            subtotal = subtotal.add(lineTotal);

            order.getItems().add(OrderItem.builder()
                    .productId(product.getId())
                    .vendorId(product.getVendorId())
                    .vendorName(product.getVendorName() != null ? product.getVendorName() : "TradeSphere Vendor")
                    .productName(product.getName())
                    .category(product.getCategory())
                    .sku(product.getSku())
                    .quantity(itemReq.quantity())
                    .price(product.getPrice())
                    .build());
        }

        BigDecimal safeDeliveryFee = deliveryFee != null ? deliveryFee : BigDecimal.valueOf(45);
        BigDecimal tax = subtotal.multiply(BigDecimal.valueOf(0.05));
        BigDecimal total = subtotal.add(safeDeliveryFee).add(tax);

        order.setSubtotal(subtotal);
        order.setDeliveryFee(safeDeliveryFee);
        order.setTax(tax);
        order.setTotalAmount(total);
        order.setTotalAmountCents(toCents(total));

        Order savedOrder = orderRepository.save(order);
        eventPublisher.publishEvent(new OrderCreatedEvent(
                savedOrder.getId(),
                buyerId,
                buyerName,
                savedOrder.getTotalAmount(),
                savedOrder.getItems()
        ));

        return savedOrder;
    }

    public Order getById(String orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found"));
    }

    public List<Order> getBuyerOrders(String buyerId) {
        return orderRepository.findByBuyerId(buyerId);
    }

    public List<Order> getVendorOrders(String vendorId) {
        return orderRepository.findByItemsVendorId(vendorId);
    }

    public List<Order> getAll() {
        return orderRepository.findAll();
    }

    public Order markPaidHeld(
            String orderId,
            String checkoutSessionId,
            String paymentIntentId,
            String chargeId
    ) {
        Order order = getById(orderId);
        if (order.getStatus() == Order.OrderStatus.PAID_HELD) {
            order.setCheckoutSessionId(checkoutSessionId);
            order.setPaymentIntentId(paymentIntentId);
            order.setChargeId(chargeId);
            return orderRepository.save(order);
        }

        stateMachine.requireTransition(order.getStatus(), Order.OrderStatus.PAID_HELD);
        for (OrderItem item : order.getItems()) {
            productService.deductStock(item.getProductId(), item.getQuantity());
        }

        order.setCheckoutSessionId(checkoutSessionId);
        order.setPaymentIntentId(paymentIntentId);
        order.setChargeId(chargeId);
        order.setStatus(Order.OrderStatus.PAID_HELD);
        return orderRepository.save(order);
    }

    public Order markPhotoProofReceived(String orderId, String photoProofUrl) {
        if (photoProofUrl == null || photoProofUrl.isBlank()) {
            throw new IllegalArgumentException("A photo proof URL is required.");
        }
        Order order = getById(orderId);
        stateMachine.requireTransition(order.getStatus(), Order.OrderStatus.PHOTO_PROOF_RECEIVED);
        order.setPhotoProofUrl(photoProofUrl);
        order.setStatus(Order.OrderStatus.PHOTO_PROOF_RECEIVED);
        return orderRepository.save(order);
    }

    public Order markOutForDelivery(String orderId) {
        Order order = getById(orderId);
        stateMachine.requireTransition(order.getStatus(), Order.OrderStatus.OUT_FOR_DELIVERY);
        order.setStatus(Order.OrderStatus.OUT_FOR_DELIVERY);
        return orderRepository.save(order);
    }

    public Order markAccepted(String orderId) {
        Order order = getById(orderId);
        stateMachine.requireTransition(order.getStatus(), Order.OrderStatus.ACCEPTED);
        order.setStatus(Order.OrderStatus.ACCEPTED);
        return orderRepository.save(order);
    }

    public Order markSellerPaid(String orderId) {
        Order order = getById(orderId);
        stateMachine.requireTransition(order.getStatus(), Order.OrderStatus.SELLER_PAID);
        order.setStatus(Order.OrderStatus.SELLER_PAID);
        return orderRepository.save(order);
    }

    public Order markRefused(String orderId) {
        Order order = getById(orderId);
        stateMachine.requireTransition(order.getStatus(), Order.OrderStatus.REFUSED);
        order.setStatus(Order.OrderStatus.REFUSED);
        return orderRepository.save(order);
    }

    public Order markRefunded(String orderId, String refundId) {
        Order order = getById(orderId);
        if (order.getStatus() == Order.OrderStatus.REFUNDED) {
            return order;
        }
        stateMachine.requireTransition(order.getStatus(), Order.OrderStatus.REFUNDED);
        order.setRefundId(refundId);
        order.setStatus(Order.OrderStatus.REFUNDED);
        return orderRepository.save(order);
    }

    public Order saveTransferId(String orderId, String sellerId, String transferId) {
        Order order = getById(orderId);
        if (order.getTransferIds() == null) {
            order.setTransferIds(new java.util.HashMap<>());
        }
        order.getTransferIds().put(sellerId, transferId);
        return orderRepository.save(order);
    }

    public Order saveRefundId(String orderId, String refundId) {
        Order order = getById(orderId);
        order.setRefundId(refundId);
        return orderRepository.save(order);
    }

    public Order saveCheckoutSessionId(String orderId, String checkoutSessionId) {
        Order order = getById(orderId);
        order.setCheckoutSessionId(checkoutSessionId);
        return orderRepository.save(order);
    }

    private long toCents(BigDecimal amount) {
        return amount.movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    public record CartItemRequest(String productId, int quantity) {}
}