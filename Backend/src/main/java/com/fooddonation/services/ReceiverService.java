package com.fooddonation.services;

import com.fooddonation.dao.DonationRequestDao;
import com.fooddonation.dao.FoodDonationDao;
import com.fooddonation.models.DonationRequest;
import com.fooddonation.models.FoodDonation;
import com.fooddonation.models.enums.DonationStatus;
import com.fooddonation.models.enums.RequestStatus;
import com.fooddonation.services.receiver.ReceiverException;
import com.fooddonation.util.ConnectionFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** Receiver use cases, including race-safe creation of donation requests. */
public class ReceiverService {
    private final ConnectionFactory connectionFactory;
    private final FoodDonationDao foodDonationDao;
    private final DonationRequestDao donationRequestDao;
    private final Clock clock;

    public ReceiverService(ConnectionFactory connectionFactory,
                           FoodDonationDao foodDonationDao,
                           DonationRequestDao donationRequestDao) {
        this(connectionFactory, foodDonationDao, donationRequestDao, Clock.systemUTC());
    }

    public ReceiverService(ConnectionFactory connectionFactory,
                           FoodDonationDao foodDonationDao,
                           DonationRequestDao donationRequestDao,
                           Clock clock) {
        this.connectionFactory = connectionFactory;
        this.foodDonationDao = foodDonationDao;
        this.donationRequestDao = donationRequestDao;
        this.clock = clock;
    }

    /** Lists unexpired donations that are open to requests, including donations already requested by others. */
    public List<FoodDonation> listAvailableDonations() throws SQLException {
        LocalDateTime now = LocalDateTime.now(clock);
        try (Connection connection = connectionFactory.getConnection()) {
            return foodDonationDao.findAvailable(connection, now);
        }
    }

    /** Searches requestable donations by a case-insensitive pickup-location substring. */
    public List<FoodDonation> searchAvailableDonations(String location) throws SQLException {
        String search = validateLocationSearch(location);
        LocalDateTime now = LocalDateTime.now(clock);
        try (Connection connection = connectionFactory.getConnection()) {
            return foodDonationDao.searchAvailableByLocation(connection, search, now);
        }
    }

    /**
     * Creates a pending request and moves an AVAILABLE donation to REQUESTED.
     * The donation row is locked before duplicate checks and inserts. That serializes
     * requests for one donation, while still allowing different receivers to compete.
     */
    public DonationRequest createRequest(long receiverId, long donationId) throws SQLException {
        if (receiverId <= 0) {
            throw ReceiverException.badRequest("A valid receiver account is required");
        }
        if (donationId <= 0) {
            throw ReceiverException.badRequest("Donation ID must be a positive integer");
        }

        boolean expiredAndCommitted = false;
        DonationRequest created = null;
        try (Connection connection = connectionFactory.getConnection()) {
            connection.setAutoCommit(false);
            try {
                FoodDonation donation = foodDonationDao.findByIdForUpdate(connection, donationId)
                        .orElseThrow(() -> ReceiverException.notFound("Donation not found"));
                LocalDateTime now = LocalDateTime.now(clock);

                if (!donation.getExpiryTime().isAfter(now)) {
                    if (donation.getStatus() == DonationStatus.AVAILABLE
                            || donation.getStatus() == DonationStatus.REQUESTED) {
                        foodDonationDao.updateStatus(connection, donationId, DonationStatus.EXPIRED);
                        donationRequestDao.rejectPendingRequestsForDonation(connection, donationId);
                        connection.commit();
                        expiredAndCommitted = true;
                    } else {
                        throw ReceiverException.conflict("This donation is no longer open for requests");
                    }
                } else {
                    if (donation.getStatus() != DonationStatus.AVAILABLE
                            && donation.getStatus() != DonationStatus.REQUESTED) {
                        throw ReceiverException.conflict("This donation is no longer open for requests");
                    }
                    if (donationRequestDao.existsForDonationAndReceiver(
                            connection, donationId, receiverId)) {
                        throw ReceiverException.conflict("You have already requested this donation");
                    }

                    DonationRequest request = new DonationRequest(donationId, receiverId);
                    long requestId = donationRequestDao.create(connection, request);
                    request.setRequestId(requestId);
                    request.setRequestDate(now);

                    if (donation.getStatus() == DonationStatus.AVAILABLE
                            && foodDonationDao.updateStatus(
                                    connection, donationId, DonationStatus.REQUESTED) != 1) {
                        throw ReceiverException.conflict("Donation status changed; reload and try again");
                    }

                    connection.commit();
                    created = request;
                }
            } catch (SQLException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
        }

        if (expiredAndCommitted) {
            throw ReceiverException.conflict(
                    "Donation deadline has passed; donation was marked expired and pending requests were rejected");
        }
        return created;
    }

    /** Returns only requests created by the authenticated receiver. */
    public List<DonationRequest> listMyRequests(long receiverId) throws SQLException {
        if (receiverId <= 0) {
            throw ReceiverException.badRequest("A valid receiver account is required");
        }
        try (Connection connection = connectionFactory.getConnection()) {
            return donationRequestDao.findByReceiverId(connection, receiverId);
        }
    }

    /** Hides requests belonging to other receivers by returning 404 instead of exposing their records. */
    public DonationRequest getMyRequest(long receiverId, long requestId) throws SQLException {
        if (receiverId <= 0 || requestId <= 0) {
            throw ReceiverException.badRequest("Valid receiver and request IDs are required");
        }
        try (Connection connection = connectionFactory.getConnection()) {
            DonationRequest request = donationRequestDao.findById(connection, requestId)
                    .orElseThrow(() -> ReceiverException.notFound("Donation request not found"));
            if (request.getReceiverId() != receiverId) {
                throw ReceiverException.notFound("Donation request not found");
            }
            return request;
        }
    }

    private static String validateLocationSearch(String location) {
        if (location == null || location.isBlank()) {
            throw ReceiverException.badRequest("A location search term is required");
        }
        String value = location.trim();
        if (value.length() < 2 || value.length() > 100) {
            throw ReceiverException.badRequest("Location search must contain 2 to 100 characters");
        }
        return value;
    }
}
