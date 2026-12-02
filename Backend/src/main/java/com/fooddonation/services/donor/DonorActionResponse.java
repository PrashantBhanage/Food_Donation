package com.fooddonation.services.donor;

/** Result returned after a donor accepts or rejects a receiver request. */
public record DonorActionResponse(
        long requestId,
        long donationId,
        String requestStatus,
        String donationStatus,
        String message
) { }
