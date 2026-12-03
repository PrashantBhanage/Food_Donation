package com.fooddonation.services;

import com.fooddonation.dao.DonationRequestDao;
import com.fooddonation.dao.FeedbackDao;
import com.fooddonation.dao.FoodDonationDao;
import com.fooddonation.dao.UserDao;
import com.fooddonation.models.DonationRequest;
import com.fooddonation.models.Feedback;
import com.fooddonation.models.FoodDonation;
import com.fooddonation.models.User;
import com.fooddonation.models.enums.DonationStatus;
import com.fooddonation.models.enums.RequestStatus;
import com.fooddonation.models.enums.UserRole;
import com.fooddonation.services.admin.AdminDashboardResponse;
import com.fooddonation.services.admin.AdminException;
import com.fooddonation.services.admin.AdminModerationResponse;
import com.fooddonation.services.admin.AdminUserView;
import com.fooddonation.util.ConnectionFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Administrative reporting and account moderation use cases. */
public class AdminService {
    private final ConnectionFactory connectionFactory;
    private final UserDao userDao;
    private final FoodDonationDao foodDonationDao;
    private final DonationRequestDao donationRequestDao;
    private final FeedbackDao feedbackDao;

    public AdminService(ConnectionFactory connectionFactory,
                        UserDao userDao,
                        FoodDonationDao foodDonationDao,
                        DonationRequestDao donationRequestDao,
                        FeedbackDao feedbackDao) {
        this.connectionFactory = connectionFactory;
        this.userDao = userDao;
        this.foodDonationDao = foodDonationDao;
        this.donationRequestDao = donationRequestDao;
        this.feedbackDao = feedbackDao;
    }

    public AdminDashboardResponse dashboard() throws SQLException {
        try (Connection connection = connectionFactory.getConnection()) {
            List<User> users = userDao.findAll(connection);
            List<FoodDonation> donations = foodDonationDao.findAll(connection);
            List<DonationRequest> requests = donationRequestDao.findAll(connection);
            List<Feedback> feedback = feedbackDao.findAll(connection);

            long donors = users.stream().filter(user -> user.getRole() == UserRole.DONOR).count();
            long receivers = users.stream().filter(user -> user.getRole() == UserRole.RECEIVER).count();
            long admins = users.stream().filter(user -> user.getRole() == UserRole.ADMIN).count();
            long blocked = users.stream().filter(User::isBlocked).count();

            long available = donations.stream()
                    .filter(donation -> donation.getStatus() == DonationStatus.AVAILABLE).count();
            long requested = donations.stream()
                    .filter(donation -> donation.getStatus() == DonationStatus.REQUESTED).count();
            long completed = donations.stream()
                    .filter(donation -> donation.getStatus() == DonationStatus.COMPLETED).count();
            long expired = donations.stream()
                    .filter(donation -> donation.getStatus() == DonationStatus.EXPIRED).count();

            long pending = requests.stream()
                    .filter(request -> request.getStatus() == RequestStatus.PENDING).count();
            long accepted = requests.stream()
                    .filter(request -> request.getStatus() == RequestStatus.ACCEPTED).count();
            long rejected = requests.stream()
                    .filter(request -> request.getStatus() == RequestStatus.REJECTED).count();
            double averageRating = feedback.stream()
                    .mapToInt(Feedback::getRating).average().orElse(0.0);

            return new AdminDashboardResponse(
                    users.size(), donors, receivers, admins, blocked,
                    donations.size(), available, requested, completed, expired,
                    requests.size(), pending, accepted, rejected,
                    feedback.size(), averageRating);
        }
    }

    /** Returns a password-hash-free projection of users; an empty role filter means all users. */
    public List<AdminUserView> listUsers(String roleFilter) throws SQLException {
        Optional<UserRole> role = parseRole(roleFilter);
        try (Connection connection = connectionFactory.getConnection()) {
            List<User> users = role.isPresent()
                    ? userDao.findByRole(connection, role.get())
                    : userDao.findAll(connection);
            return users.stream().map(AdminService::toUserView).toList();
        }
    }

    public List<FoodDonation> listDonations() throws SQLException {
        try (Connection connection = connectionFactory.getConnection()) {
            return foodDonationDao.findAll(connection);
        }
    }

    public List<DonationRequest> listRequests() throws SQLException {
        try (Connection connection = connectionFactory.getConnection()) {
            return donationRequestDao.findAll(connection);
        }
    }

    public List<Feedback> listFeedback() throws SQLException {
        try (Connection connection = connectionFactory.getConnection()) {
            return feedbackDao.findAll(connection);
        }
    }

    /**
     * Blocks or unblocks only donor/receiver accounts. The account row is locked so
     * concurrent admin actions cannot race with the role and current-state checks.
     */
    public AdminModerationResponse setUserBlocked(long adminId, long targetUserId, boolean blocked)
            throws SQLException {
        if (adminId <= 0 || targetUserId <= 0) {
            throw AdminException.badRequest("Admin ID and target user ID must be positive integers");
        }
        if (adminId == targetUserId) {
            throw AdminException.forbidden("Administrators cannot block or unblock their own account");
        }

        try (Connection connection = connectionFactory.getConnection()) {
            connection.setAutoCommit(false);
            try {
                User target = userDao.findByIdForUpdate(connection, targetUserId)
                        .orElseThrow(() -> AdminException.notFound("Target account not found"));
                if (target.getRole() == UserRole.ADMIN) {
                    throw AdminException.forbidden("Admin accounts cannot be moderated through this endpoint");
                }

                if (target.isBlocked() == blocked) {
                    connection.commit();
                    return moderationResponse(target, blocked, false);
                }

                int updated = userDao.updateBlockedStatus(connection, targetUserId, blocked);
                if (updated != 1) {
                    throw new SQLException("Account moderation did not update exactly one row");
                }
                target.setBlocked(blocked);
                connection.commit();
                return moderationResponse(target, blocked, true);
            } catch (SQLException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
        }
    }

    private static Optional<UserRole> parseRole(String roleFilter) {
        if (roleFilter == null || roleFilter.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UserRole.valueOf(roleFilter.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException exception) {
            throw AdminException.badRequest("role must be DONOR, RECEIVER, or ADMIN");
        }
    }

    private static AdminUserView toUserView(User user) {
        return new AdminUserView(user.getUserId(), user.getName(), user.getEmail(),
                user.getPhone(), user.getAddress(), user.getRole().name(), user.isBlocked());
    }

    private static AdminModerationResponse moderationResponse(
            User target, boolean blocked, boolean changed) {
        String message;
        if (!changed) {
            message = blocked ? "Account was already blocked" : "Account was already active";
        } else {
            message = blocked ? "Account blocked successfully" : "Account unblocked successfully";
        }
        return new AdminModerationResponse(target.getUserId(), target.getRole().name(), blocked, changed, message);
    }
}
