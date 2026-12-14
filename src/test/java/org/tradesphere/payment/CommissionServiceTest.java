package org.tradesphere.payment;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CommissionServiceTest {
    private final CommissionService service = new CommissionService();

    @Test
    void appliesNoCommissionDuringFirstMonth() {
        Instant joined = Instant.parse("2026-01-01T00:00:00Z");

        CommissionService.Commission commission = service.calculate(
                10_000L,
                joined,
                Instant.parse("2026-01-31T23:59:59Z")
        );

        assertEquals(0L, commission.commissionCents());
        assertEquals(10_000L, commission.sellerShareCents());
        assertEquals(0L, commission.commissionPercent());
    }

    @Test
    void appliesTenPercentAfterFirstMonth() {
        Instant joined = Instant.parse("2026-01-01T00:00:00Z");

        CommissionService.Commission commission = service.calculate(
                10_001L,
                joined,
                Instant.parse("2026-02-01T00:00:00Z")
        );

        assertEquals(1_000L, commission.commissionCents());
        assertEquals(9_001L, commission.sellerShareCents());
        assertEquals(10L, commission.commissionPercent());
    }
}
