package org.tradesphere.payment;

import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.tradesphere.order.Order;
import org.tradesphere.order.OrderRepository;
import org.tradesphere.order.OrderService;
import org.tradesphere.user.User;
import org.tradesphere.user.UserRepository;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping({"/api/v1/payments", "/payments"})
public class PaymentController {
    private final StripePaymentService paymentService;
    private final StripeWebhookService webhookService;
    private final OrderService orderService;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final String frontendUrl;

    public PaymentController(
            StripePaymentService paymentService,
            StripeWebhookService webhookService,
            OrderService orderService,
            OrderRepository orderRepository,
            UserRepository userRepository,
            @Value("${frontend.url:http://localhost:5173}") String frontendUrl
    ) {
        this.paymentService = paymentService;
        this.webhookService = webhookService;
        this.orderService = orderService;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    @PostMapping("/checkout-session")
    public ResponseEntity<CheckoutSessionResponse> createCheckoutSession(
            Authentication authentication,
            @RequestBody CheckoutSessionRequest request
    ) {
        User buyer = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "User not found."
                ));

        Order order = orderService.placeOrder(
                buyer.getId(),
                request.buyerName() != null && !request.buyerName().isBlank()
                        ? request.buyerName()
                        : buyer.getFullName(),
                request.shippingAddress(),
                request.deliveryMethod(),
                request.paymentMethod(),
                request.deliveryFee(),
                request.items()
        );

        try {
            Session session = paymentService.createCheckoutSession(
                    order,
                    buyer.getEmail(),
                    frontendUrl
            );
            order = orderService.saveCheckoutSessionId(order.getId(), session.getId());
            return ResponseEntity.ok(
                    new CheckoutSessionResponse(order.getId(), session.getUrl())
            );
        } catch (StripeException | RuntimeException exception) {
            orderRepository.delete(order);
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to create Stripe Checkout.",
                    exception
            );
        }
    }

    @PostMapping("/webhook")
    public ResponseEntity<String> handleWebhook(
            @RequestHeader("Stripe-Signature") String signature,
            @RequestBody String payload
    ) {
        try {
            webhookService.handlePayload(payload, signature);
            return ResponseEntity.ok("Webhook received");
        } catch (SignatureVerificationException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Stripe signature.",
                    exception
            );
        } catch (StripeException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Stripe webhook processing failed.",
                    exception
            );
        }
    }

    @GetMapping("/me")
    public ResponseEntity<List<Payment>> getMyPayments(Authentication authentication) {
        User buyer = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "User not found."
                ));
        return ResponseEntity.ok(paymentService.getPaymentsByBuyer(buyer.getId()));
    }

    @GetMapping("/vendor/{vendorId}")
    public ResponseEntity<List<Payment>> getVendorPayments(@PathVariable String vendorId) {
        return ResponseEntity.ok(paymentService.getPaymentsByVendor(vendorId));
    }

    @GetMapping("/order/{orderId}")
    public ResponseEntity<Payment> getPaymentByOrder(@PathVariable String orderId) {
        return ResponseEntity.ok(paymentService.getPaymentByOrder(orderId));
    }

    public record CheckoutSessionRequest(
            String buyerName,
            String shippingAddress,
            String deliveryMethod,
            String paymentMethod,
            BigDecimal deliveryFee,
            List<OrderService.CartItemRequest> items
    ) {}

    public record CheckoutSessionResponse(String orderId, String url) {}
}
