package com.fooddonation.services.admin;

/** Aggregate operational metrics for the admin dashboard. */
public record AdminDashboardResponse(
        long totalUsers,
        long donors,
        long receivers,
        long admins,
        long blockedUsers,
        long totalDonations,
        long availableDonations,
        long requestedDonations,
        long completedDonations,
        long expiredDonations,
        long totalRequests,
        long pendingRequests,
        long acceptedRequests,
        long rejectedRequests,
        long totalFeedback,
        double averageFeedbackRating
) { }
