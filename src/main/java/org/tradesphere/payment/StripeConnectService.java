package org.tradesphere.payment;

import com.stripe.exception.StripeException;
import com.stripe.model.Account;
import com.stripe.model.AccountLink;
import com.stripe.param.AccountCreateParams;
import com.stripe.param.AccountLinkCreateParams;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.tradesphere.user.User;
import org.tradesphere.user.UserRepository;

import java.time.Instant;

@Service
public class StripeConnectService {
    private final UserRepository userRepository;
    private final String frontendUrl;

    public StripeConnectService(
            UserRepository userRepository,
            @Value("${frontend.url:http://localhost:5173}") String frontendUrl
    ) {
        this.userRepository = userRepository;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    public AccountLink createOnboardingLink(User seller) throws StripeException {
        if (seller.getStripeAccountId() == null || seller.getStripeAccountId().isBlank()) {
            AccountCreateParams.Capabilities capabilities =
                    AccountCreateParams.Capabilities.builder()
                            .setCardPayments(
                                    AccountCreateParams.Capabilities.CardPayments.builder()
                                            .setRequested(true)
                                            .build()
                            )
                            .setTransfers(
                                    AccountCreateParams.Capabilities.Transfers.builder()
                                            .setRequested(true)
                                            .build()
                            )
                            .build();

            AccountCreateParams params = AccountCreateParams.builder()
                    .setType(AccountCreateParams.Type.EXPRESS)
                    .setCountry("CA")
                    .setDefaultCurrency("cad")
                    .setEmail(seller.getEmail())
                    .setCapabilities(capabilities)
                    .putMetadata("seller_id", seller.getId())
                    .build();
            Account account = Account.create(params);
            seller.setStripeAccountId(account.getId());
            seller.setStripeOnboardingStatus(User.StripeOnboardingStatus.PENDING);
            seller.setStripeOnboardingUpdatedAt(Instant.now());
            seller = userRepository.save(seller);
        }

        AccountLinkCreateParams params = AccountLinkCreateParams.builder()
                .setAccount(seller.getStripeAccountId())
                .setType(AccountLinkCreateParams.Type.ACCOUNT_ONBOARDING)
                .setRefreshUrl(frontendUrl + "/vendor-workspace?stripe_refresh=true")
                .setReturnUrl(frontendUrl + "/vendor-workspace?stripe_return=true")
                .build();
        return AccountLink.create(params);
    }

    public SellerConnectStatus getStatus(User seller) throws StripeException {
        if (seller.getStripeAccountId() == null || seller.getStripeAccountId().isBlank()) {
            return new SellerConnectStatus(
                    User.StripeOnboardingStatus.NOT_STARTED,
                    false,
                    false,
                    false
            );
        }
        Account account = Account.retrieve(seller.getStripeAccountId());
        updateStatus(seller, account);
        return new SellerConnectStatus(
                seller.getStripeOnboardingStatus(),
                seller.isStripeChargesEnabled(),
                seller.isStripePayoutsEnabled(),
                seller.isStripeDetailsSubmitted()
        );
    }

    public void handleAccountUpdated(Account account) {
        userRepository.findByStripeAccountId(account.getId())
                .ifPresent(user -> {
                    updateStatus(user, account);
                    userRepository.save(user);
                });
    }

    private void updateStatus(User seller, Account account) {
        boolean chargesEnabled = Boolean.TRUE.equals(account.getChargesEnabled());
        boolean payoutsEnabled = Boolean.TRUE.equals(account.getPayoutsEnabled());
        boolean detailsSubmitted = Boolean.TRUE.equals(account.getDetailsSubmitted());

        seller.setStripeChargesEnabled(chargesEnabled);
        seller.setStripePayoutsEnabled(payoutsEnabled);
        seller.setStripeDetailsSubmitted(detailsSubmitted);
        seller.setStripeOnboardingStatus(
                chargesEnabled && payoutsEnabled && detailsSubmitted
                        ? User.StripeOnboardingStatus.COMPLETE
                        : User.StripeOnboardingStatus.PENDING
        );
        seller.setStripeOnboardingUpdatedAt(Instant.now());
        userRepository.save(seller);
    }

    public record SellerConnectStatus(
            User.StripeOnboardingStatus status,
            boolean chargesEnabled,
            boolean payoutsEnabled,
            boolean detailsSubmitted
    ) {}
}
