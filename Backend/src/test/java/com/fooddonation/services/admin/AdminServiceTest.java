package com.fooddonation.services.admin;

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
import com.fooddonation.services.AdminService;
import com.fooddonation.util.ConnectionFactory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class AdminServiceTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 3, 10, 0);

    @Test
    void blocksDonorTransactionally() throws Exception {
        Fixture fixture = new Fixture();
        fixture.addUser(2L, UserRole.DONOR, false);

        AdminModerationResponse result = fixture.service.setUserBlocked(1L, 2L, true);

        assertTrue(result.blocked());
        assertTrue(result.changed());
        assertTrue(fixture.users.users.get(2L).isBlocked());
        assertEquals(1, fixture.users.updateCount);
        assertTrue(fixture.connection.committed);
        assertFalse(fixture.connection.rolledBack);
    }

    @Test
    void administratorCannotBlockTheirOwnAccount() {
        Fixture fixture = new Fixture();
        fixture.addUser(1L, UserRole.ADMIN, false);

        AdminException error = assertThrows(AdminException.class,
                () -> fixture.service.setUserBlocked(1L, 1L, true));

        assertEquals(403, error.getStatusCode());
        assertFalse(fixture.connection.transactionStarted);
    }

    @Test
    void administratorCannotModerateAnotherAdmin() {
        Fixture fixture = new Fixture();
        fixture.addUser(2L, UserRole.ADMIN, false);

        AdminException error = assertThrows(AdminException.class,
                () -> fixture.service.setUserBlocked(1L, 2L, true));

        assertEquals(403, error.getStatusCode());
        assertTrue(fixture.connection.rolledBack);
        assertEquals(0, fixture.users.updateCount);
    }

    @Test
    void repeatedBlockIsIdempotent() throws Exception {
        Fixture fixture = new Fixture();
        fixture.addUser(2L, UserRole.RECEIVER, true);

        AdminModerationResponse result = fixture.service.setUserBlocked(1L, 2L, true);

        assertTrue(result.blocked());
        assertFalse(result.changed());
        assertEquals(0, fixture.users.updateCount);
        assertTrue(fixture.connection.committed);
    }

    @Test
    void invalidRoleFilterIsRejectedBeforeDatabaseAccess() {
        AdminService service = new AdminService(() -> {
            throw new AssertionError("Invalid role must be rejected before DB access");
        }, null, null, null, null);

        AdminException error = assertThrows(AdminException.class,
                () -> service.listUsers("SUPERUSER"));

        assertEquals(400, error.getStatusCode());
    }

    @Test
    void dashboardCountsRolesStatusesAndFeedbackRating() throws Exception {
        Fixture fixture = new Fixture();
        fixture.addUser(1L, UserRole.ADMIN, false);
        fixture.addUser(2L, UserRole.DONOR, false);
        fixture.addUser(3L, UserRole.RECEIVER, true);
        fixture.donations = List.of(
                donation(1L, DonationStatus.AVAILABLE),
                donation(2L, DonationStatus.REQUESTED),
                donation(3L, DonationStatus.COMPLETED),
                donation(4L, DonationStatus.EXPIRED));
        fixture.requests = List.of(
                request(1L, RequestStatus.PENDING),
                request(2L, RequestStatus.ACCEPTED),
                request(3L, RequestStatus.ACCEPTED),
                request(4L, RequestStatus.REJECTED));
        fixture.feedback = List.of(
                new Feedback(1L, 2L, "Helpful", 5),
                new Feedback(2L, 3L, "Good", 3));

        AdminDashboardResponse result = fixture.service.dashboard();

        assertEquals(3L, result.totalUsers());
        assertEquals(1L, result.donors());
        assertEquals(1L, result.receivers());
        assertEquals(1L, result.admins());
        assertEquals(1L, result.blockedUsers());
        assertEquals(4L, result.totalDonations());
        assertEquals(1L, result.availableDonations());
        assertEquals(1L, result.requestedDonations());
        assertEquals(1L, result.completedDonations());
        assertEquals(1L, result.expiredDonations());
        assertEquals(4L, result.totalRequests());
        assertEquals(1L, result.pendingRequests());
        assertEquals(2L, result.acceptedRequests());
        assertEquals(1L, result.rejectedRequests());
        assertEquals(2L, result.totalFeedback());
        assertEquals(4.0, result.averageFeedbackRating(), 0.0001);
    }

    @Test
    void userListingReturnsSafeProjectionWithoutPasswordHash() throws Exception {
        Fixture fixture = new Fixture();
        fixture.users.users.put(4L, new User(4L, "Safe User", "safe@example.test",
                "SECRET_HASH", "9876543210", "Pune", UserRole.DONOR, false));

        AdminUserView result = fixture.service.listUsers("donor").get(0);

        assertEquals(4L, result.userId());
        assertEquals("safe@example.test", result.email());
        assertFalse(List.of(AdminUserView.class.getRecordComponents()).stream()
                .anyMatch(component -> component.getName().toLowerCase().contains("password")));
    }

    private static FoodDonation donation(long id, DonationStatus status) {
        return new FoodDonation(id, 2L, "Rice", "Veg", new BigDecimal("1.00"),
                NOW.minusHours(1), NOW.plusHours(2), "Pune", status);
    }

    private static DonationRequest request(long id, RequestStatus status) {
        return new DonationRequest(id, 1L, id + 10, NOW.minusMinutes(1), status);
    }

    private static final class Fixture {
        private final FakeConnection connection = new FakeConnection();
        private final FakeUserDao users = new FakeUserDao();
        private List<FoodDonation> donations = List.of();
        private List<DonationRequest> requests = List.of();
        private List<Feedback> feedback = List.of();
        private final AdminService service;

        private Fixture() {
            FoodDonationDao foodDao = new FoodDonationDao() {
                @Override public long create(Connection c, FoodDonation d) { return 0; }
                @Override public Optional<FoodDonation> findById(Connection c, long id) { return Optional.empty(); }
                @Override public Optional<FoodDonation> findByIdForUpdate(Connection c, long id) { return Optional.empty(); }
                @Override public List<FoodDonation> findByDonorId(Connection c, long id) { return List.of(); }
                @Override public List<FoodDonation> findAll(Connection c) { return donations; }
                @Override public List<FoodDonation> findAvailable(Connection c, LocalDateTime asOf) { return List.of(); }
                @Override public List<FoodDonation> searchAvailableByLocation(Connection c, String location, LocalDateTime asOf) { return List.of(); }
                @Override public int updateStatus(Connection c, long id, DonationStatus status) { return 0; }
                @Override public int markExpired(Connection c, LocalDateTime asOf) { return 0; }
            };
            DonationRequestDao requestDao = new DonationRequestDao() {
                @Override public long create(Connection c, DonationRequest request) { return 0; }
                @Override public Optional<DonationRequest> findById(Connection c, long id) { return Optional.empty(); }
                @Override public Optional<DonationRequest> findByIdForUpdate(Connection c, long id) { return Optional.empty(); }
                @Override public boolean existsForDonationAndReceiver(Connection c, long donationId, long receiverId) { return false; }
                @Override public List<DonationRequest> findByDonationId(Connection c, long id) { return List.of(); }
                @Override public List<DonationRequest> findByReceiverId(Connection c, long id) { return List.of(); }
                @Override public List<DonationRequest> findAll(Connection c) { return requests; }
                @Override public int updateStatus(Connection c, long id, RequestStatus status) { return 0; }
                @Override public int rejectOtherPendingRequests(Connection c, long donationId, long acceptedRequestId) { return 0; }
                @Override public int rejectPendingRequestsForDonation(Connection c, long donationId) { return 0; }
                @Override public int countPendingByDonationId(Connection c, long donationId) { return 0; }
            };
            FeedbackDao feedbackDao = new FeedbackDao() {
                @Override public long create(Connection c, Feedback value) { return 0; }
                @Override public List<Feedback> findByUserId(Connection c, long userId) { return List.of(); }
                @Override public List<Feedback> findAll(Connection c) { return feedback; }
            };
            ConnectionFactory factory = () -> connection.proxy;
            service = new AdminService(factory, users, foodDao, requestDao, feedbackDao);
        }

        private void addUser(long id, UserRole role, boolean blocked) {
            users.users.put(id, new User(id, "User " + id, "user" + id + "@example.test",
                    "HASH", "9876543210", "Pune", role, blocked));
        }
    }

    private static final class FakeUserDao implements UserDao {
        private final Map<Long, User> users = new HashMap<>();
        private int updateCount;

        @Override public long create(Connection c, User user) { return 0; }
        @Override public Optional<User> findById(Connection c, long id) {
            return Optional.ofNullable(users.get(id));
        }
        @Override public Optional<User> findByIdForUpdate(Connection c, long id) {
            return findById(c, id);
        }
        @Override public Optional<User> findByEmail(Connection c, String email) {
            return users.values().stream().filter(user -> user.getEmail().equals(email)).findFirst();
        }
        @Override public List<User> findAll(Connection c) { return new ArrayList<>(users.values()); }
        @Override public List<User> findByRole(Connection c, UserRole role) {
            return users.values().stream().filter(user -> user.getRole() == role).toList();
        }
        @Override public int updateBlockedStatus(Connection c, long id, boolean blocked) {
            User user = users.get(id);
            if (user == null) return 0;
            user.setBlocked(blocked);
            updateCount++;
            return 1;
        }
    }

    private static final class FakeConnection {
        private boolean autoCommit = true;
        private boolean transactionStarted;
        private boolean committed;
        private boolean rolledBack;
        private final Connection proxy = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[]{Connection.class}, (object, method, args) -> {
                    return switch (method.getName()) {
                        case "getAutoCommit" -> autoCommit;
                        case "setAutoCommit" -> {
                            autoCommit = (boolean) args[0];
                            if (!autoCommit) transactionStarted = true;
                            yield null;
                        }
                        case "commit" -> { committed = true; yield null; }
                        case "rollback" -> { rolledBack = true; yield null; }
                        case "close" -> null;
                        case "isClosed" -> false;
                        case "toString" -> "FakeConnection";
                        default -> defaultValue(method.getReturnType());
                    };
                });

        private static Object defaultValue(Class<?> type) {
            if (!type.isPrimitive() || type == void.class) return null;
            if (type == boolean.class) return false;
            if (type == int.class) return 0;
            if (type == long.class) return 0L;
            return null;
        }
    }
}
