package org.tradesphere.payment;

import com.stripe.exception.StripeException;
import com.stripe.model.AccountLink;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.tradesphere.user.User;
import org.tradesphere.user.UserRepository;

@RestController
@RequestMapping({"/api/v1/sellers/connect", "/sellers/connect"})
public class SellerConnectController {
    private final StripeConnectService connectService;
    private final UserRepository userRepository;

    public SellerConnectController(
            StripeConnectService connectService,
            UserRepository userRepository
    ) {
        this.connectService = connectService;
        this.userRepository = userRepository;
    }

    @PostMapping("/onboard")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN')")
    public ResponseEntity<OnboardingResponse> createOnboardingLink(
            Authentication authentication
    ) {
        User seller = requireSeller(authentication);
        try {
            AccountLink link = connectService.createOnboardingLink(seller);
            return ResponseEntity.ok(new OnboardingResponse(link.getUrl()));
        } catch (StripeException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to create Stripe onboarding.",
                    exception
            );
        }
    }

    @GetMapping("/status")
    @PreAuthorize("hasAnyRole('VENDOR','ADMIN')")
    public ResponseEntity<StripeConnectService.SellerConnectStatus> getStatus(
            Authentication authentication
    ) {
        User seller = requireSeller(authentication);
        try {
            return ResponseEntity.ok(connectService.getStatus(seller));
        } catch (StripeException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to check Stripe onboarding.",
                    exception
            );
        }
    }

    private User requireSeller(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not authenticated.");
        }
        return userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "User not found."
                ));
    }

    public record OnboardingResponse(String url) {}
}
