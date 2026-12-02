package com.fooddonation.services;

import com.fooddonation.dao.CategoryDao;
import com.fooddonation.dao.DonationRequestDao;
import com.fooddonation.dao.FoodDonationDao;
import com.fooddonation.models.Category;
import com.fooddonation.models.DonationRequest;
import com.fooddonation.models.FoodDonation;
import com.fooddonation.models.enums.DonationStatus;
import com.fooddonation.models.enums.RequestStatus;
import com.fooddonation.services.donor.DonorActionResponse;
import com.fooddonation.services.donor.DonorException;
import com.fooddonation.util.ConnectionFactory;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Donor use cases. Multi-row decisions are committed or rolled back as one transaction. */
public class DonorService {
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("99999999.99");
    private final ConnectionFactory connectionFactory;
    private final FoodDonationDao foodDonationDao;
    private final DonationRequestDao donationRequestDao;
    private final CategoryDao categoryDao;
    private final Clock clock;

    public DonorService(ConnectionFactory connectionFactory,
                        FoodDonationDao foodDonationDao,
                        DonationRequestDao donationRequestDao,
                        CategoryDao categoryDao) {
        this(connectionFactory, foodDonationDao, donationRequestDao, categoryDao, Clock.systemUTC());
    }

    public DonorService(ConnectionFactory connectionFactory,
                        FoodDonationDao foodDonationDao,
                        DonationRequestDao donationRequestDao,
                        CategoryDao categoryDao,
                        Clock clock) {
        this.connectionFactory = connectionFactory;
        this.foodDonationDao = foodDonationDao;
        this.donationRequestDao = donationRequestDao;
        this.categoryDao = categoryDao;
        this.clock = clock;
    }

    public FoodDonation addDonation(long donorId, String foodName, String foodCategory,
                                    BigDecimal quantity, String preparedTime,
                                    String expiryTime, String location) throws SQLException {
        if (donorId <= 0) throw DonorException.badRequest("A valid donor account is required");
        String validFoodName = requiredText(foodName, "Food name", 2, 150);
        String requestedCategory = requiredText(foodCategory, "Food category", 1, 20);
        BigDecimal validQuantity = validateQuantity(quantity);
        String validLocation = requiredText(location, "Pickup location", 2, 255);
        LocalDateTime validPreparedTime = parseDateTime(preparedTime, "Preparation time");
        LocalDateTime validExpiryTime = parseDateTime(expiryTime, "Safe collection deadline");
        LocalDateTime now = LocalDateTime.now(clock);

        if (validPreparedTime.isAfter(now)) {
            throw DonorException.badRequest("Preparation time cannot be in the future");
        }
        if (!validExpiryTime.isAfter(validPreparedTime)) {
            throw DonorException.badRequest("Safe collection deadline must be after preparation time");
        }
        if (!validExpiryTime.isAfter(now)) {
            throw DonorException.badRequest("Safe collection deadline must be in the future");
        }

        try (Connection connection = connectionFactory.getConnection()) {
            Optional<Category> category = categoryDao.findByName(connection, requestedCategory);
            if (category.isEmpty()) {
                throw DonorException.badRequest("Food category must be Veg or Non-veg");
            }
            FoodDonation donation = new FoodDonation(donorId, validFoodName,
                    category.get().getCategoryName(), validQuantity, validPreparedTime,
                    validExpiryTime, validLocation);
            long donationId = foodDonationDao.create(connection, donation);
            donation.setDonationId(donationId);
            return donation;
        }
    }

    /** Returns only records owned by the authenticated donor. */
    public List<FoodDonation> listMyDonations(long donorId) throws SQLException {
        try (Connection connection = connectionFactory.getConnection()) {
            return foodDonationDao.findByDonorId(connection, donorId);
        }
    }

    /** Historical donations are those already completed or expired. */
    public List<FoodDonation> listDonationHistory(long donorId) throws SQLException {
        return listMyDonations(donorId).stream()
                .filter(donation -> donation.getStatus() == DonationStatus.COMPLETED
                        || donation.getStatus() == DonationStatus.EXPIRED)
                .toList();
    }

    public List<DonationRequest> viewRequests(long donorId, long donationId) throws SQLException {
        try (Connection connection = connectionFactory.getConnection()) {
            FoodDonation donation = foodDonationDao.findById(connection, donationId)
                    .orElseThrow(() -> DonorException.notFound("Donation not found"));
            requireOwnership(donation, donorId);
            return donationRequestDao.findByDonationId(connection, donationId);
        }
    }

    public DonorActionResponse acceptRequest(long donorId, long requestId) throws SQLException {
        return decideRequest(donorId, requestId, true);
    }

    public DonorActionResponse rejectRequest(long donorId, long requestId) throws SQLException {
        return decideRequest(donorId, requestId, false);
    }

    private DonorActionResponse decideRequest(long donorId, long requestId, boolean accept)
            throws SQLException {
        if (donorId <= 0 || requestId <= 0) {
            throw DonorException.badRequest("Valid donor and request IDs are required");
        }

        boolean expiredAndCommitted = false;
        DonorActionResponse response = null;
        try (Connection connection = connectionFactory.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // Read once to discover the donation ID, then lock the donation before re-reading the request.
                DonationRequest initialRequest = donationRequestDao.findById(connection, requestId)
                        .orElseThrow(() -> DonorException.notFound("Donation request not found"));
                FoodDonation donation = foodDonationDao.findByIdForUpdate(
                                connection, initialRequest.getDonationId())
                        .orElseThrow(() -> DonorException.notFound("Donation not found"));
                requireOwnership(donation, donorId);

                DonationRequest request = donationRequestDao.findByIdForUpdate(connection, requestId)
                        .orElseThrow(() -> DonorException.notFound("Donation request not found"));
                if (request.getDonationId() != donation.getDonationId()) {
                    throw DonorException.conflict("Donation request changed; reload and try again");
                }
                if (request.getStatus() != RequestStatus.PENDING) {
                    throw DonorException.conflict("This request has already been processed");
                }

                LocalDateTime now = LocalDateTime.now(clock);
                if (!donation.getExpiryTime().isAfter(now)) {
                    if (donation.getStatus() != DonationStatus.COMPLETED
                            && donation.getStatus() != DonationStatus.EXPIRED) {
                        foodDonationDao.updateStatus(connection, donation.getDonationId(), DonationStatus.EXPIRED);
                        donationRequestDao.rejectPendingRequestsForDonation(connection, donation.getDonationId());
                        connection.commit();
                        expiredAndCommitted = true;
                    } else {
                        throw DonorException.conflict("This donation is no longer available for a request decision");
                    }
                } else {
                    if (donation.getStatus() != DonationStatus.REQUESTED) {
                        throw DonorException.conflict("Donation is not awaiting receiver requests");
                    }

                    if (accept) {
                        if (donationRequestDao.updateStatus(connection, requestId, RequestStatus.ACCEPTED) != 1) {
                            throw DonorException.conflict("Request could not be accepted; reload and try again");
                        }
                        donationRequestDao.rejectOtherPendingRequests(
                                connection, donation.getDonationId(), requestId);
                        if (foodDonationDao.updateStatus(connection, donation.getDonationId(),
                                DonationStatus.COMPLETED) != 1) {
                            throw DonorException.conflict("Donation status changed; reload and try again");
                        }
                        response = new DonorActionResponse(requestId, donation.getDonationId(),
                                RequestStatus.ACCEPTED.name(), DonationStatus.COMPLETED.name(),
                                "Request accepted and other pending requests rejected");
                    } else {
                        if (donationRequestDao.updateStatus(connection, requestId, RequestStatus.REJECTED) != 1) {
                            throw DonorException.conflict("Request could not be rejected; reload and try again");
                        }
                        int remaining = donationRequestDao.countPendingByDonationId(
                                connection, donation.getDonationId());
                        DonationStatus nextDonationStatus = remaining == 0
                                ? DonationStatus.AVAILABLE : DonationStatus.REQUESTED;
                        if (remaining == 0 && foodDonationDao.updateStatus(
                                connection, donation.getDonationId(), nextDonationStatus) != 1) {
                            throw DonorException.conflict("Donation status changed; reload and try again");
                        }
                        response = new DonorActionResponse(requestId, donation.getDonationId(),
                                RequestStatus.REJECTED.name(), nextDonationStatus.name(),
                                remaining == 0 ? "Request rejected; donation is available again"
                                        : "Request rejected; other pending requests remain");
                    }
                    connection.commit();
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
            throw DonorException.conflict("Donation deadline has passed; donation and pending requests were marked expired/rejected");
        }
        return response;
    }

    private static void requireOwnership(FoodDonation donation, long donorId) {
        if (donation.getDonorId() != donorId) {
            throw DonorException.forbidden("You can only manage your own donations");
        }
    }

    private static BigDecimal validateQuantity(BigDecimal quantity) {
        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw DonorException.badRequest("Quantity must be greater than zero");
        }
        if (quantity.compareTo(MAX_QUANTITY) > 0 || quantity.stripTrailingZeros().scale() > 2) {
            throw DonorException.badRequest("Quantity must fit DECIMAL(10,2)");
        }
        return quantity;
    }

    private static LocalDateTime parseDateTime(String value, String field) {
        if (value == null || value.isBlank()) {
            throw DonorException.badRequest(field + " is required in ISO format");
        }
        try {
            return LocalDateTime.parse(value.trim());
        } catch (DateTimeParseException exception) {
            throw DonorException.badRequest(field + " must use ISO format, for example 2026-12-02T18:30:00");
        }
    }

    private static String requiredText(String value, String field, int min, int max) {
        if (value == null) throw DonorException.badRequest(field + " is required");
        String trimmed = value.trim();
        if (trimmed.length() < min || trimmed.length() > max) {
            throw DonorException.badRequest(field + " must contain " + min + " to " + max + " characters");
        }
        return trimmed;
    }
}
