package com.fooddonation.services.donor;

import com.fooddonation.dao.CategoryDao;
import com.fooddonation.dao.DonationRequestDao;
import com.fooddonation.dao.FoodDonationDao;
import com.fooddonation.models.Category;
import com.fooddonation.models.DonationRequest;
import com.fooddonation.models.FoodDonation;
import com.fooddonation.models.enums.DonationStatus;
import com.fooddonation.models.enums.RequestStatus;
import com.fooddonation.services.DonorService;
import com.fooddonation.util.ConnectionFactory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class DonorServiceTransactionTest {
    private static final long DONOR_ID = 7L;
    private static final long DONATION_ID = 90L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 2, 12, 0);

    @Test
    void acceptCommitsSelectedRequestRejectsOthersAndCompletesDonation() throws Exception {
        Fixture fixture = new Fixture(NOW.plusHours(2));
        fixture.addRequest(1001L);
        fixture.addRequest(1002L);

        DonorActionResponse result = fixture.service.acceptRequest(DONOR_ID, 1001L);

        assertEquals("ACCEPTED", result.requestStatus());
        assertEquals(DonationStatus.COMPLETED, fixture.donation.getStatus());
        assertEquals(RequestStatus.ACCEPTED, fixture.requests.get(1001L).getStatus());
        assertEquals(RequestStatus.REJECTED, fixture.requests.get(1002L).getStatus());
        assertTrue(fixture.connection.committed);
        assertFalse(fixture.connection.rolledBack);
    }

    @Test
    void rejectingLastPendingRequestMakesDonationAvailableAgain() throws Exception {
        Fixture fixture = new Fixture(NOW.plusHours(2));
        fixture.addRequest(1001L);

        DonorActionResponse result = fixture.service.rejectRequest(DONOR_ID, 1001L);

        assertEquals("REJECTED", result.requestStatus());
        assertEquals(RequestStatus.REJECTED, fixture.requests.get(1001L).getStatus());
        assertEquals(DonationStatus.AVAILABLE, fixture.donation.getStatus());
        assertTrue(fixture.connection.committed);
    }

    @Test
    void expiredDonationIsMarkedExpiredAndAllPendingRequestsRejected() {
        Fixture fixture = new Fixture(NOW);
        fixture.addRequest(1001L);
        fixture.addRequest(1002L);

        DonorException error = assertThrows(DonorException.class,
                () -> fixture.service.acceptRequest(DONOR_ID, 1001L));

        assertEquals(409, error.getStatusCode());
        assertEquals(DonationStatus.EXPIRED, fixture.donation.getStatus());
        assertEquals(RequestStatus.REJECTED, fixture.requests.get(1001L).getStatus());
        assertEquals(RequestStatus.REJECTED, fixture.requests.get(1002L).getStatus());
        assertTrue(fixture.connection.committed);
        assertFalse(fixture.connection.rolledBack);
    }

    @Test
    void anotherDonorCannotAcceptTheRequestAndTransactionRollsBack() {
        Fixture fixture = new Fixture(NOW.plusHours(2));
        fixture.addRequest(1001L);

        DonorException error = assertThrows(DonorException.class,
                () -> fixture.service.acceptRequest(999L, 1001L));

        assertEquals(403, error.getStatusCode());
        assertEquals(RequestStatus.PENDING, fixture.requests.get(1001L).getStatus());
        assertEquals(DonationStatus.REQUESTED, fixture.donation.getStatus());
        assertTrue(fixture.connection.rolledBack);
        assertFalse(fixture.connection.committed);
    }

    private static final class Fixture {
        private final FakeConnection connection = new FakeConnection();
        private final FoodDonation donation = new FoodDonation(DONATION_ID, DONOR_ID,
                "Cooked Rice", "Veg", new BigDecimal("5.00"), NOW.minusHours(1),
                NOW.plusHours(2), "Pune", DonationStatus.REQUESTED);
        private final java.util.Map<Long, DonationRequest> requests = new java.util.HashMap<>();
        private final DonorService service;

        private Fixture(LocalDateTime expiry) {
            donation.setExpiryTime(expiry);
            FoodDonationDao foodDao = new FoodDonationDao() {
                @Override public long create(Connection c, FoodDonation d) { return 1; }
                @Override public Optional<FoodDonation> findById(Connection c, long id) {
                    return id == DONATION_ID ? Optional.of(donation) : Optional.empty();
                }
                @Override public Optional<FoodDonation> findByIdForUpdate(Connection c, long id) {
                    return findById(c, id);
                }
                @Override public List<FoodDonation> findByDonorId(Connection c, long id) { return List.of(donation); }
                @Override public List<FoodDonation> findAll(Connection c) { return List.of(donation); }
                @Override public List<FoodDonation> findAvailable(Connection c, LocalDateTime asOf) { return List.of(); }
                @Override public List<FoodDonation> searchAvailableByLocation(Connection c, String location, LocalDateTime asOf) { return List.of(); }
                @Override public int updateStatus(Connection c, long id, DonationStatus status) {
                    donation.setStatus(status); return 1;
                }
                @Override public int markExpired(Connection c, LocalDateTime asOf) { return 0; }
            };
            DonationRequestDao requestDao = new DonationRequestDao() {
                @Override public long create(Connection c, DonationRequest request) { return 1; }
                @Override public Optional<DonationRequest> findById(Connection c, long id) {
                    return Optional.ofNullable(requests.get(id));
                }
                @Override public Optional<DonationRequest> findByIdForUpdate(Connection c, long id) {
                    return findById(c, id);
                }
                @Override public boolean existsForDonationAndReceiver(Connection c, long donationId, long receiverId) {
                    return requests.values().stream().anyMatch(r -> r.getDonationId() == donationId
                            && r.getReceiverId() == receiverId);
                }
                @Override public List<DonationRequest> findByDonationId(Connection c, long id) {
                    return requests.values().stream().filter(r -> r.getDonationId() == id).toList();
                }
                @Override public List<DonationRequest> findByReceiverId(Connection c, long id) { return List.of(); }
                @Override public List<DonationRequest> findAll(Connection c) { return new ArrayList<>(requests.values()); }
                @Override public int updateStatus(Connection c, long id, RequestStatus status) {
                    DonationRequest request = requests.get(id);
                    if (request == null) return 0;
                    request.setStatus(status); return 1;
                }
                @Override public int rejectOtherPendingRequests(Connection c, long donationId, long acceptedId) {
                    int changed = 0;
                    for (DonationRequest request : requests.values()) {
                        if (request.getDonationId() == donationId && request.getRequestId() != acceptedId
                                && request.getStatus() == RequestStatus.PENDING) {
                            request.setStatus(RequestStatus.REJECTED); changed++;
                        }
                    }
                    return changed;
                }
                @Override public int rejectPendingRequestsForDonation(Connection c, long donationId) {
                    int changed = 0;
                    for (DonationRequest request : requests.values()) {
                        if (request.getDonationId() == donationId && request.getStatus() == RequestStatus.PENDING) {
                            request.setStatus(RequestStatus.REJECTED); changed++;
                        }
                    }
                    return changed;
                }
                @Override public int countPendingByDonationId(Connection c, long donationId) {
                    return (int) requests.values().stream().filter(r -> r.getDonationId() == donationId
                            && r.getStatus() == RequestStatus.PENDING).count();
                }
            };
            CategoryDao categoryDao = new CategoryDao() {
                @Override public List<Category> findAll(Connection c) { return List.of(); }
                @Override public Optional<Category> findByName(Connection c, String name) { return Optional.empty(); }
            };
            ConnectionFactory connectionFactory = () -> connection.proxy;
            service = new DonorService(connectionFactory, foodDao, requestDao, categoryDao,
                    Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        }

        private void addRequest(long requestId) {
            requests.put(requestId, new DonationRequest(requestId, DONATION_ID,
                    requestId + 5000, NOW.minusMinutes(5), RequestStatus.PENDING));
        }
    }

    private static final class FakeConnection {
        private boolean autoCommit = true;
        private boolean committed;
        private boolean rolledBack;
        private final Connection proxy = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[]{Connection.class}, (object, method, args) -> {
                    return switch (method.getName()) {
                        case "getAutoCommit" -> autoCommit;
                        case "setAutoCommit" -> { autoCommit = (boolean) args[0]; yield null; }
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
