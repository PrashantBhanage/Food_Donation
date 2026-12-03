package com.fooddonation.dao;

import com.fooddonation.dao.impl.FoodDonationDaoImpl;
import com.fooddonation.dao.impl.UserDaoImpl;
import com.fooddonation.models.User;
import com.fooddonation.models.enums.UserRole;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class PreparedStatementDaoTest {
    @Test
    void userFindByEmailBindsEmailAndMapsRow() throws Exception {
        Map<String, Object> row = new HashMap<>();
        row.put("user_id", 27L);
        row.put("name", "Test Donor");
        row.put("email", "donor@example.test");
        row.put("password_hash", "$2a$12$test-hash");
        row.put("phone", "9876543210");
        row.put("address", "Pune");
        row.put("role", "DONOR");
        row.put("is_blocked", false);
        JdbcFixture fixture = new JdbcFixture(List.of(row));

        Optional<User> result =
                new UserDaoImpl().findByEmail(fixture.connection(), "donor@example.test");

        assertTrue(result.isPresent());
        assertEquals(27L, result.get().getUserId());
        assertEquals(UserRole.DONOR, result.get().getRole());
        assertEquals("donor@example.test", fixture.parameters.get(1));
        assertTrue(fixture.sql.startsWith("SELECT user_id, name, email"));
        assertFalse(fixture.createStatementUsed, "DAO must not use Statement for SQL");
    }

    @Test
    void userFindByIdForUpdateBindsIdAndLocksTheRow() throws Exception {
        Map<String, Object> row = new HashMap<>();
        row.put("user_id", 42L);
        row.put("name", "Locked Donor");
        row.put("email", "locked@example.test");
        row.put("password_hash", "$2a$12$test-hash");
        row.put("phone", "9876543210");
        row.put("address", "Pune");
        row.put("role", "DONOR");
        row.put("is_blocked", false);
        JdbcFixture fixture = new JdbcFixture(List.of(row));

        Optional<User> result = new UserDaoImpl().findByIdForUpdate(fixture.connection(), 42L);

        assertTrue(result.isPresent());
        assertEquals(42L, result.get().getUserId());
        assertTrue(fixture.sql.endsWith("FOR UPDATE"));
        assertEquals(42L, fixture.parameters.get(1));
        assertFalse(fixture.createStatementUsed, "DAO must use PreparedStatement");
    }

    @Test
    void availableDonationsQueryIncludesOpenRequestedDonationsAndFiltersExpiredRecords() throws Exception {
        JdbcFixture fixture = new JdbcFixture(List.of());
        LocalDateTime asOf = LocalDateTime.of(2026, 12, 2, 10, 30);

        List<?> result = new FoodDonationDaoImpl().findAvailable(fixture.connection(), asOf);

        assertTrue(result.isEmpty());
        assertTrue(fixture.sql.contains("status IN (?,?)"));
        assertTrue(fixture.sql.contains("expiry_time>?"));
        assertEquals("AVAILABLE", fixture.parameters.get(1));
        assertEquals("REQUESTED", fixture.parameters.get(2));
        assertEquals(Timestamp.valueOf(asOf), fixture.parameters.get(3));
        assertFalse(fixture.createStatementUsed, "DAO must use PreparedStatement");
    }

    @Test
    void locationSearchUsesRequestableStatusesExpiryAndBoundSearchText() throws Exception {
        JdbcFixture fixture = new JdbcFixture(List.of());
        LocalDateTime asOf = LocalDateTime.of(2026, 12, 2, 10, 30);

        List<?> result = new FoodDonationDaoImpl().searchAvailableByLocation(
                fixture.connection(), "Pune Camp", asOf);

        assertTrue(result.isEmpty());
        assertTrue(fixture.sql.contains("status IN (?,?)"));
        assertTrue(fixture.sql.contains("expiry_time>?"));
        assertEquals("AVAILABLE", fixture.parameters.get(1));
        assertEquals("REQUESTED", fixture.parameters.get(2));
        assertEquals(Timestamp.valueOf(asOf), fixture.parameters.get(3));
        assertEquals("%Pune Camp%", fixture.parameters.get(4));
    }

    @Test
    void requestDuplicateCheckBindsDonationAndReceiverIds() throws Exception {
        JdbcFixture fixture = new JdbcFixture(List.of());

        boolean exists = new com.fooddonation.dao.impl.DonationRequestDaoImpl()
                .existsForDonationAndReceiver(fixture.connection(), 90L, 21L);

        assertFalse(exists);
        assertTrue(fixture.sql.contains("donation_id=? AND receiver_id=?"));
        assertEquals(90L, fixture.parameters.get(1));
        assertEquals(21L, fixture.parameters.get(2));
        assertFalse(fixture.createStatementUsed, "DAO must use PreparedStatement");
    }

    private static final class JdbcFixture {
        private final List<Map<String, Object>> rows;
        private final Map<Integer, Object> parameters = new HashMap<>();
        private String sql = "";
        private boolean createStatementUsed;

        private JdbcFixture(List<Map<String, Object>> rows) {
            this.rows = rows;
        }

        private Connection connection() {
            InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
                case "prepareStatement" -> {
                    sql = (String) args[0];
                    yield preparedStatement();
                }
                case "createStatement" -> {
                    createStatementUsed = true;
                    throw new AssertionError("Statement must not be used");
                }
                case "isClosed" -> false;
                case "close" -> null;
                case "toString" -> "JdbcFixtureConnection";
                default -> defaultValue(method.getReturnType());
            };
            return (Connection) Proxy.newProxyInstance(
                    Connection.class.getClassLoader(), new Class<?>[]{Connection.class}, handler);
        }

        private PreparedStatement preparedStatement() {
            InvocationHandler handler = (proxy, method, args) -> {
                if (method.getName().startsWith("set") && args != null && args.length >= 2
                        && args[0] instanceof Integer index) {
                    parameters.put(index, args[1]);
                    return null;
                }
                return switch (method.getName()) {
                    case "executeQuery" -> resultSet();
                    case "executeUpdate" -> 1;
                    case "close" -> null;
                    case "toString" -> "JdbcFixturePreparedStatement";
                    default -> defaultValue(method.getReturnType());
                };
            };
            return (PreparedStatement) Proxy.newProxyInstance(
                    PreparedStatement.class.getClassLoader(),
                    new Class<?>[]{PreparedStatement.class}, handler);
        }

        private ResultSet resultSet() {
            InvocationHandler handler = new InvocationHandler() {
                private int index = -1;

                @Override
                public Object invoke(Object proxy, Method method, Object[] args) {
                    return switch (method.getName()) {
                        case "next" -> ++index < rows.size();
                        case "close" -> null;
                        case "getLong", "getString", "getBoolean", "getInt",
                                "getBigDecimal", "getTimestamp" -> {
                            Object key = args[0];
                            Object value = rows.get(index).get(key);
                            yield value == null ? defaultValue(method.getReturnType()) : value;
                        }
                        case "toString" -> "JdbcFixtureResultSet";
                        default -> defaultValue(method.getReturnType());
                    };
                }
            };
            return (ResultSet) Proxy.newProxyInstance(
                    ResultSet.class.getClassLoader(), new Class<?>[]{ResultSet.class}, handler);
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
