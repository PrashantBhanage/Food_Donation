package com.fooddonation.services.receiver;

import com.fooddonation.services.ReceiverService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReceiverServiceValidationTest {
    private ReceiverService service() {
        return new ReceiverService(() -> {
            throw new AssertionError("Invalid input must be rejected before opening a DB connection");
        }, null, null);
    }

    @Test
    void rejectsNonPositiveReceiverId() {
        ReceiverException error = assertThrows(ReceiverException.class,
                () -> service().createRequest(0L, 90L));
        assertEquals(400, error.getStatusCode());
    }

    @Test
    void rejectsNonPositiveDonationId() {
        ReceiverException error = assertThrows(ReceiverException.class,
                () -> service().createRequest(21L, 0L));
        assertEquals(400, error.getStatusCode());
    }

    @Test
    void rejectsEmptyLocationSearch() {
        ReceiverException error = assertThrows(ReceiverException.class,
                () -> service().searchAvailableDonations("  "));
        assertEquals(400, error.getStatusCode());
    }
}
