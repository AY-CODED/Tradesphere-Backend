# TradeSphere Backend

Spring Boot backend for KuroMart, a Thompson, Manitoba local marketplace.

## Required environment variables

Copy `.env.example` to `.env` and set TEST-mode values:

- `MONGODB_URI`
- `JWT_SECRET`
- `STRIPE_SECRET_KEY`
- `STRIPE_WEBHOOK_SECRET`
- `STRIPE_PUBLISHABLE_KEY`
- `FRONTEND_URL`
- `CORS_ALLOWED_ORIGINS`

The Stripe keys must be TEST-mode keys. Never commit `.env` or real keys.

## Run locally

```bash
./mvnw spring-boot:run
```

The API runs on `http://localhost:8080`.

## Stripe CLI webhook forwarding

```bash
stripe login
stripe listen --forward-to localhost:8080/api/v1/payments/webhook
```

Copy the CLI webhook signing secret into `STRIPE_WEBHOOK_SECRET`.

## Test payment

Use Stripe's test card:

- Card: `4242 4242 4242 4242`
- Expiry: any future date
- CVC: any three digits
- Postal code: any valid postal code

Checkout is CAD and uses Stripe Prebuilt Checkout.

## Order payment flow

1. The frontend calls `POST /api/v1/payments/checkout-session`.
2. The backend creates a pending order and a Stripe Checkout Session.
3. Stripe redirects the buyer to Checkout.
4. `checkout.session.completed` is verified by webhook signature and marks the order `PAID_HELD`.
5. The seller uploads an exact-item photo proof.
6. The order moves to `PHOTO_PROOF_RECEIVED`, then `OUT_FOR_DELIVERY`.
7. At the door, the buyer opens and inspects the box.
8. Acceptance creates a Stripe Transfer to the seller's connected account.
9. Refusal creates a full Stripe Refund.

The seller receives 100% during their first month and 90% after the first month.
The standard KuroMart commission is 10%, with 0% commission during the seller's first month.

## Stripe Connect

- `POST /api/v1/sellers/connect/onboard` creates or reuses a Canadian Express account and returns an Account Link.
- `GET /api/v1/sellers/connect/status` returns onboarding status.
- `account.updated` webhook events refresh seller onboarding status.
