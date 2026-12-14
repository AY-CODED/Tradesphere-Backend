package org.tradesphere.payment;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneOffset;

@Service
public class CommissionService {
    public static final long STANDARD_COMMISSION_PERCENT = 10;
    public static final long FIRST_MONTH_COMMISSION_PERCENT = 0;

    public Commission calculate(long totalAmountCents, Instant sellerCreatedAt, Instant now) {
        if (totalAmountCents < 0) {
            throw new IllegalArgumentException("Total amount cannot be negative.");
        }

        long commissionPercent = isFirstMonth(sellerCreatedAt, now)
                ? FIRST_MONTH_COMMISSION_PERCENT
                : STANDARD_COMMISSION_PERCENT;
        long commissionCents = totalAmountCents * commissionPercent / 100;
        long sellerShareCents = totalAmountCents - commissionCents;
        return new Commission(commissionCents, sellerShareCents, commissionPercent);
    }

    private boolean isFirstMonth(Instant sellerCreatedAt, Instant now) {
        if (sellerCreatedAt == null) {
            return false;
        }
        Instant firstMonthEnds = sellerCreatedAt
                .atZone(ZoneOffset.UTC)
                .plusMonths(1)
                .toInstant();
        return now.isBefore(firstMonthEnds);
    }

    public record Commission(long commissionCents, long sellerShareCents, long commissionPercent) {}
}
