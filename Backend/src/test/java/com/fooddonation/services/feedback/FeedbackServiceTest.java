package com.fooddonation.services.feedback;

import com.fooddonation.dao.FeedbackDao;
import com.fooddonation.models.Feedback;
import com.fooddonation.services.FeedbackService;
import com.fooddonation.util.ConnectionFactory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FeedbackServiceTest {
    @Test
    void submitsTrimmedFeedbackForAuthenticatedUser() throws Exception {
        Fixture fixture = new Fixture();

        Feedback created = fixture.service.submitFeedback(17L, "  Helpful service!  ", 5);

        assertEquals(501L, created.getFeedbackId());
        assertEquals(17L, created.getUserId());
        assertEquals("Helpful service!", created.getMessage());
        assertEquals(5, created.getRating());
        assertEquals(1, fixture.saved.size());
    }

    @Test
    void listsOnlyTheAuthenticatedUsersFeedback() throws Exception {
        Fixture fixture = new Fixture();
        fixture.saved.add(new Feedback(10L, 17L, "My feedback", 4));
        fixture.saved.add(new Feedback(11L, 18L, "Someone else's feedback", 2));

        List<Feedback> result = fixture.service.listMyFeedback(17L);

        assertEquals(1, result.size());
        assertEquals(17L, result.get(0).getUserId());
        assertEquals("My feedback", result.get(0).getMessage());
        assertEquals(17L, fixture.lastQueriedUserId);
    }

    @Test
    void rejectsInvalidRatingBeforeDatabaseAccess() {
        FeedbackService service = new FeedbackService(() -> {
            throw new AssertionError("Invalid feedback must be rejected before DB access");
        }, null);

        FeedbackException error = assertThrows(FeedbackException.class,
                () -> service.submitFeedback(17L, "Good", 6));

        assertEquals(400, error.getStatusCode());
    }

    @Test
    void rejectsBlankFeedbackBeforeDatabaseAccess() {
        FeedbackService service = new FeedbackService(() -> {
            throw new AssertionError("Invalid feedback must be rejected before DB access");
        }, null);

        FeedbackException error = assertThrows(FeedbackException.class,
                () -> service.submitFeedback(17L, "   ", 4));

        assertEquals(400, error.getStatusCode());
    }

    @Test
    void rejectsOverlongFeedbackBeforeDatabaseAccess() {
        FeedbackService service = new FeedbackService(() -> {
            throw new AssertionError("Invalid feedback must be rejected before DB access");
        }, null);

        FeedbackException error = assertThrows(FeedbackException.class,
                () -> service.submitFeedback(17L, "x".repeat(2001), 4));

        assertEquals(400, error.getStatusCode());
    }

    @Test
    void rejectsInvalidUserIdBeforeDatabaseAccess() {
        FeedbackService service = new FeedbackService(() -> {
            throw new AssertionError("Invalid user must be rejected before DB access");
        }, null);

        FeedbackException error = assertThrows(FeedbackException.class,
                () -> service.listMyFeedback(0L));

        assertEquals(400, error.getStatusCode());
    }

    private static final class Fixture {
        private final List<Feedback> saved = new ArrayList<>();
        private long lastQueriedUserId;
        private final FeedbackService service;

        private Fixture() {
            FeedbackDao dao = new FeedbackDao() {
                @Override
                public long create(Connection connection, Feedback feedback) {
                    saved.add(feedback);
                    return 501L;
                }

                @Override
                public List<Feedback> findByUserId(Connection connection, long userId) {
                    lastQueriedUserId = userId;
                    return saved.stream().filter(item -> item.getUserId() == userId).toList();
                }

                @Override
                public List<Feedback> findAll(Connection connection) {
                    return List.copyOf(saved);
                }
            };
            ConnectionFactory factory = () -> (Connection) Proxy.newProxyInstance(
                    Connection.class.getClassLoader(), new Class<?>[]{Connection.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "close" -> null;
                        case "isClosed" -> false;
                        case "toString" -> "FeedbackTestConnection";
                        default -> defaultValue(method.getReturnType());
                    });
            service = new FeedbackService(factory, dao);
        }

        private static Object defaultValue(Class<?> type) {
            if (!type.isPrimitive() || type == void.class) return null;
            if (type == boolean.class) return false;
            if (type == byte.class) return (byte) 0;
            if (type == short.class) return (short) 0;
            if (type == int.class) return 0;
            if (type == long.class) return 0L;
            if (type == float.class) return 0F;
            if (type == double.class) return 0D;
            if (type == char.class) return '\0';
            return null;
        }
    }
}
