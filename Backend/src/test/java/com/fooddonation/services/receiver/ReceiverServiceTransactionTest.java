package com.fooddonation.services.receiver;

import com.fooddonation.dao.DonationRequestDao;
import com.fooddonation.dao.FoodDonationDao;
import com.fooddonation.models.DonationRequest;
import com.fooddonation.models.FoodDonation;
import com.fooddonation.models.enums.DonationStatus;
import com.fooddonation.models.enums.RequestStatus;
import com.fooddonation.services.ReceiverService;
import com.fooddonation.util.ConnectionFactory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class ReceiverServiceTransactionTest {
    private static final long DONOR_ID = 7L;
    private static final long DONATION_ID = 90L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 2, 12, 0);

    @Test
    void firstRequestChangesDonationToRequestedAndCommits() throws Exception {
        Fixture fixture = new Fixture(DonationStatus.AVAILABLE, NOW.plusHours(2));

        DonationRequest created = fixture.service.createRequest(21L, DONATION_ID);

        assertEquals(2001L, created.getRequestId());
        assertEquals(21L, created.getReceiverId());
        assertEquals(DONATION_ID, created.getDonationId());
        assertEquals(RequestStatus.PENDING, created.getStatus());
        assertEquals(NOW, created.getRequestDate());
        assertEquals(DonationStatus.REQUESTED, fixture.donation.getStatus());
        assertTrue(fixture.connection.committed);
        assertFalse(fixture.connection.rolledBack);
    }

    @Test
    void differentReceiversCanSubmitCompetingRequests() throws Exception {
        Fixture fixture = new Fixture(DonationStatus.REQUESTED, NOW.plusHours(2));

        DonationRequest first = fixture.service.createRequest(21L, DONATION_ID);
        DonationRequest second = fixture.service.createRequest(22L, DONATION_ID);

        assertEquals(RequestStatus.PENDING, first.getStatus());
        assertEquals(RequestStatus.PENDING, second.getStatus());
        assertEquals(2, fixture.requests.size());
        assertEquals(DonationStatus.REQUESTED, fixture.donation.getStatus());
        assertTrue(fixture.connection.committed);
    }

    @Test
    void sameReceiverCannotRequestTheSameDonationTwice() {
        Fixture fixture = new Fixture(DonationStatus.REQUESTED, NOW.plusHours(2));
        fixture.addRequest(1900L, 21L);

        ReceiverException error = assertThrows(ReceiverException.class,
                () -> fixture.service.createRequest(21L, DONATION_ID));

        assertEquals(409, error.getStatusCode());
        assertEquals(1, fixture.requests.size());
        assertEquals(DonationStatus.REQUESTED, fixture.donation.getStatus());
        assertTrue(fixture.connection.rolledBack);
        assertFalse(fixture.connection.committed);
    }

    @Test
    void completedDonationCannotBeRequested() {
        Fixture fixture = new Fixture(DonationStatus.COMPLETED, NOW.plusHours(2));

        ReceiverException error = assertThrows(ReceiverException.class,
                () -> fixture.service.createRequest(21L, DONATION_ID));

        assertEquals(409, error.getStatusCode());
        assertTrue(fixture.requests.isEmpty());
        assertTrue(fixture.connection.rolledBack);
    }

    @Test
    void expiredDonationAndItsPendingRequestsAreClosedAtomically() {
        Fixture fixture = new Fixture(DonationStatus.REQUESTED, NOW);
        fixture.addRequest(1900L, 21L);
        fixture.addRequest(1901L, 22L);

        ReceiverException error = assertThrows(ReceiverException.class,
                () -> fixture.service.createRequest(23L, DONATION_ID));

        assertEquals(409, error.getStatusCode());
        assertEquals(DonationStatus.EXPIRED, fixture.donation.getStatus());
        assertEquals(RequestStatus.REJECTED, fixture.requests.get(1900L).getStatus());
        assertEquals(RequestStatus.REJECTED, fixture.requests.get(1901L).getStatus());
        assertTrue(fixture.connection.committed);
        assertFalse(fixture.connection.rolledBack);
    }

    @Test
    void receiverCannotReadAnotherReceiversRequest() {
        Fixture fixture = new Fixture(DonationStatus.REQUESTED, NOW.plusHours(2));
        fixture.addRequest(1900L, 21L);

        ReceiverException error = assertThrows(ReceiverException.class,
                () -> fixture.service.getMyRequest(22L, 1900L));

        assertEquals(404, error.getStatusCode());
    }

    @Test
    void receiverCanReadOwnRequest() throws Exception {
        Fixture fixture = new Fixture(DonationStatus.REQUESTED, NOW.plusHours(2));
        fixture.addRequest(1900L, 21L);

        DonationRequest result = fixture.service.getMyRequest(21L, 1900L);

        assertEquals(1900L, result.getRequestId());
        assertEquals(21L, result.getReceiverId());
    }

    private static final class Fixture {
        private final FakeConnection connection = new FakeConnection();
        private final FoodDonation donation = new FoodDonation(DONATION_ID, DONOR_ID,
                "Cooked Rice", "Veg", new BigDecimal("5.00"), NOW.minusHours(1),
                NOW.plusHours(2), "Pune", DonationStatus.AVAILABLE);
        private final Map<Long, DonationRequest> requests = new HashMap<>();
        private long nextRequestId = 2001L;
        private final ReceiverService service;

        private Fixture(DonationStatus status, LocalDateTime expiry) {
            donation.setStatus(status);
            donation.setExpiryTime(expiry);
            FoodDonationDao foodDao = new FoodDonationDao() {
                @Override public long create(Connection c, FoodDonation d) { return 1L; }
                @Override public Optional<FoodDonation> findById(Connection c, long id) {
                    return id == DONATION_ID ? Optional.of(donation) : Optional.empty();
                }
                @Override public Optional<FoodDonation> findByIdForUpdate(Connection c, long id) {
                    return findById(c, id);
                }
                @Override public List<FoodDonation> findByDonorId(Connection c, long id) { return List.of(); }
                @Override public List<FoodDonation> findAll(Connection c) { return List.of(donation); }
                @Override public List<FoodDonation> findAvailable(Connection c, LocalDateTime asOf) {
                    return donation.getExpiryTime().isAfter(asOf)
                            && (donation.getStatus() == DonationStatus.AVAILABLE
                            || donation.getStatus() == DonationStatus.REQUESTED)
                            ? List.of(donation) : List.of();
                }
                @Override public List<FoodDonation> searchAvailableByLocation(
                        Connection c, String location, LocalDateTime asOf) {
                    return findAvailable(c, asOf).stream()
                            .filter(d -> d.getLocation().toLowerCase().contains(location.toLowerCase()))
                            .toList();
                }
                @Override public int updateStatus(Connection c, long id, DonationStatus nextStatus) {
                    if (id != DONATION_ID) return 0;
                    donation.setStatus(nextStatus);
                    return 1;
                }
                @Override public int markExpired(Connection c, LocalDateTime asOf) { return 0; }
            };

            DonationRequestDao requestDao = new DonationRequestDao() {
                @Override public long create(Connection c, DonationRequest request) {
                    long id = nextRequestId++;
                    requests.put(id, new DonationRequest(id, request.getDonationId(),
                            request.getReceiverId(), NOW, RequestStatus.PENDING));
                    return id;
                }
                @Override public Optional<DonationRequest> findById(Connection c, long id) {
                    return Optional.ofNullable(requests.get(id));
                }
                @Override public Optional<DonationRequest> findByIdForUpdate(Connection c, long id) {
                    return findById(c, id);
                }
                @Override public boolean existsForDonationAndReceiver(
                        Connection c, long donationId, long receiverId) {
                    return requests.values().stream().anyMatch(r -> r.getDonationId() == donationId
                            && r.getReceiverId() == receiverId);
                }
                @Override public List<DonationRequest> findByDonationId(Connection c, long id) {
                    return requests.values().stream().filter(r -> r.getDonationId() == id).toList();
                }
                @Override public List<DonationRequest> findByReceiverId(Connection c, long id) {
                    return requests.values().stream().filter(r -> r.getReceiverId() == id).toList();
                }
                @Override public List<DonationRequest> findAll(Connection c) {
                    return new ArrayList<>(requests.values());
                }
                @Override public int updateStatus(Connection c, long id, RequestStatus status) {
                    DonationRequest request = requests.get(id);
                    if (request == null) return 0;
                    request.setStatus(status);
                    return 1;
                }
                @Override public int rejectOtherPendingRequests(Connection c, long donationId, long acceptedId) {
                    return 0;
                }
                @Override public int rejectPendingRequestsForDonation(Connection c, long donationId) {
                    int changed = 0;
                    for (DonationRequest request : requests.values()) {
                        if (request.getDonationId() == donationId
                                && request.getStatus() == RequestStatus.PENDING) {
                            request.setStatus(RequestStatus.REJECTED);
                            changed++;
                        }
                    }
                    return changed;
                }
                @Override public int countPendingByDonationId(Connection c, long donationId) {
                    return (int) requests.values().stream().filter(r -> r.getDonationId() == donationId
                            && r.getStatus() == RequestStatus.PENDING).count();
                }
            };

            ConnectionFactory connectionFactory = () -> connection.proxy;
            service = new ReceiverService(connectionFactory, foodDao, requestDao,
                    Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        }

        private void addRequest(long requestId, long receiverId) {
            requests.put(requestId, new DonationRequest(requestId, DONATION_ID,
                    receiverId, NOW.minusMinutes(5), RequestStatus.PENDING));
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
