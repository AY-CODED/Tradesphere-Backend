// src/main/java/org/tradesphere/order/OrderController.java
package org.tradesphere.order;

import com.stripe.exception.StripeException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.tradesphere.payment.StripePaymentService;
import org.tradesphere.user.User;
import org.tradesphere.user.UserRepository;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping({"/orders", "/api/v1/orders"})
public class OrderController {
    private final OrderService orderService;
    private final UserRepository userRepository;
    private final StripePaymentService stripePaymentService;

    public OrderController(
            OrderService orderService,
            UserRepository userRepository,
            StripePaymentService stripePaymentService
    ) {
        this.orderService = orderService;
        this.userRepository = userRepository;
        this.stripePaymentService = stripePaymentService;
    }

    @PostMapping
    public ResponseEntity<Order> placeOrder(
            Authentication authentication,
            @RequestBody PlaceOrderRequest request
    ) {
        User buyer = null;
        if (authentication != null && authentication.getName() != null) {
            buyer = userRepository.findByEmail(authentication.getName()).orElse(null);
        }

        String resolvedBuyerId = (request.buyerId() != null && !request.buyerId().isBlank())
                ? request.buyerId()
                : (buyer != null ? buyer.getId() : "guest");

        String resolvedBuyerName = (request.buyerName() != null && !request.buyerName().isBlank())
                ? request.buyerName()
                : (buyer != null && buyer.getFullName() != null ? buyer.getFullName() : "TradeSphere Buyer");

        return ResponseEntity.ok(orderService.placeOrder(
                resolvedBuyerId,
                resolvedBuyerName,
                request.shippingAddress(),
                request.deliveryMethod(),
                request.paymentMethod(),
                request.deliveryFee(),
                request.items()
        ));
    }

    @GetMapping("/me")
    public ResponseEntity<List<Order>> getMyOrders(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return ResponseEntity.ok(List.of());
        }
        return userRepository.findByEmail(authentication.getName())
                .map(user -> ResponseEntity.ok(orderService.getBuyerOrders(user.getId())))
                .orElse(ResponseEntity.ok(List.of()));
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<Order> getOrderById(@PathVariable String orderId) {
        return ResponseEntity.ok(orderService.getById(orderId));
    }

    @GetMapping("/{orderId}/status")
    public ResponseEntity<OrderStatusResponse> getStatus(@PathVariable String orderId) {
        Order order = orderService.getById(orderId);
        return ResponseEntity.ok(new OrderStatusResponse(order.getId(), order.getStatus()));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<Order>> getAll() {
        return ResponseEntity.ok(orderService.getAll());
    }

    @PostMapping("/{orderId}/photo-proof")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN')")
    public ResponseEntity<Order> markPhotoProofReceived(
            Authentication authentication,
            @PathVariable String orderId,
            @RequestBody PhotoProofRequest request
    ) {
        User currentUser = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "User not found."
                ));
        Order order = orderService.getById(orderId);
        if (currentUser.getRole() != User.Role.ADMIN
                && order.getItems().stream()
                .noneMatch(item -> currentUser.getId().equals(item.getVendorId()))) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only the seller for this order can submit photo proof."
            );
        }
        return ResponseEntity.ok(orderService.markPhotoProofReceived(orderId, request.photoUrl()));
    }

    @PostMapping("/{orderId}/out-for-delivery")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Order> markOutForDelivery(@PathVariable String orderId) {
        return ResponseEntity.ok(orderService.markOutForDelivery(orderId));
    }

    @PostMapping("/{orderId}/accept")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Order> accept(@PathVariable String orderId) {
        try {
            return ResponseEntity.ok(stripePaymentService.acceptOrder(orderId));
        } catch (StripeException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to transfer seller funds.",
                    exception
            );
        }
    }

    @PostMapping("/{orderId}/refuse")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Order> refuse(@PathVariable String orderId) {
        try {
            return ResponseEntity.ok(stripePaymentService.refuseOrder(orderId));
        } catch (StripeException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to refund the buyer.",
                    exception
            );
        }
    }

    @GetMapping("/buyer/{buyerId}")
    public ResponseEntity<List<Order>> getBuyerOrders(@PathVariable String buyerId) {
        return ResponseEntity.ok(orderService.getBuyerOrders(buyerId));
    }

    @GetMapping("/vendor/{vendorId}")
    public ResponseEntity<List<Order>> getVendorOrders(@PathVariable String vendorId) {
        return ResponseEntity.ok(orderService.getVendorOrders(vendorId));
    }

    public record PlaceOrderRequest(
            String buyerId,
            String buyerName,
            String shippingAddress,
            String deliveryMethod,
            String paymentMethod,
            BigDecimal deliveryFee,
            List<OrderService.CartItemRequest> items
    ) {}

    public record PhotoProofRequest(String photoUrl) {}

    public record OrderStatusResponse(String orderId, Order.OrderStatus status) {}
}