package com.fooddonation.services.donor;

import com.fooddonation.services.DonorService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class DonorServiceValidationTest {
    private DonorService service() {
        return new DonorService(() -> {
            throw new AssertionError("Invalid input must be rejected before a DB connection is opened");
        }, null, null, null, Clock.fixed(Instant.parse("2026-12-02T12:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void rejectsZeroQuantityBeforeDatabaseAccess() {
        DonorException error = assertThrows(DonorException.class, () -> service().addDonation(
                10, "Cooked Rice", "Veg", BigDecimal.ZERO,
                "2026-12-02T10:00:00", "2026-12-02T15:00:00", "Pune"));
        assertEquals(400, error.getStatusCode());
    }

    @Test
    void rejectsExpiryBeforePreparation() {
        DonorException error = assertThrows(DonorException.class, () -> service().addDonation(
                10, "Cooked Rice", "Veg", new BigDecimal("2.50"),
                "2026-12-02T11:00:00", "2026-12-02T10:00:00", "Pune"));
        assertEquals(400, error.getStatusCode());
    }

    @Test
    void rejectsExpiredCollectionDeadline() {
        DonorException error = assertThrows(DonorException.class, () -> service().addDonation(
                10, "Cooked Rice", "Veg", new BigDecimal("2.50"),
                "2026-12-02T09:00:00", "2026-12-02T11:00:00", "Pune"));
        assertEquals(400, error.getStatusCode());
    }

    @Test
    void rejectsQuantityWithMoreThanTwoDecimalPlaces() {
        DonorException error = assertThrows(DonorException.class, () -> service().addDonation(
                10, "Cooked Rice", "Veg", new BigDecimal("2.555"),
                "2026-12-02T09:00:00", "2026-12-02T15:00:00", "Pune"));
        assertEquals(400, error.getStatusCode());
    }
}
