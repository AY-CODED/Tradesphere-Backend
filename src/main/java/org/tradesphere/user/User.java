// src/main/java/org/tradesphere/user/User.java
package org.tradesphere.user;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document(collection = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {
    @Id
    private String id;

    private String fullName;

    @Indexed(unique = true)
    private String email;

    private String phoneNumber;

    private String password;

    private Role role; // BUYER, VENDOR, ADMIN

    private String stripeAccountId;

    @Builder.Default
    private StripeOnboardingStatus stripeOnboardingStatus = StripeOnboardingStatus.NOT_STARTED;

    @Builder.Default
    private boolean stripeChargesEnabled = false;

    @Builder.Default
    private boolean stripePayoutsEnabled = false;

    @Builder.Default
    private boolean stripeDetailsSubmitted = false;

    private Instant stripeOnboardingUpdatedAt;

    @Builder.Default
    private Instant createdAt = Instant.now();

    public enum Role {
        BUYER, VENDOR, ADMIN
    }

    public enum StripeOnboardingStatus {
        NOT_STARTED, PENDING, COMPLETE
    }
}