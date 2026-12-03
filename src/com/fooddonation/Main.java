package com.fooddonation;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/** Food Donation Management System using Core Java, HTML, CSS, MySQL and JDBC. */
public final class Main {
    private static final String DB_URL = env("DB_URL",
            "jdbc:mysql://localhost:3306/food_donation?useSSL=false&serverTimezone=UTC");
    private static final String DB_USER = env("DB_USERNAME", "root");
    private static final String DB_PASSWORD = env("DB_PASSWORD", "");
    private static final int PORT = Integer.parseInt(env("PORT", "8080"));
    private static final int PASSWORD_ITERATIONS = 210_000;
    private static final int SESSION_HOURS = 8;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
    private static final Map<String, Session> SESSIONS = new ConcurrentHashMap<>();

    private Main() { }

    public static void main(String[] args) throws Exception {
        Class.forName("com.mysql.cj.jdbc.Driver");
        try (Connection ignored = connection()) {
            System.out.println("Connected to MySQL database: food_donation");
        }
        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/", Main::handle);
        server.setExecutor(Executors.newFixedThreadPool(10));
        Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(1)));
        server.start();
        System.out.println("Food Donation Management System: http://localhost:" + PORT);
    }

    private static void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod().toUpperCase();

            if ("/styles.css".equals(path) && "GET".equals(method)) {
                serveCss(exchange);
                return;
            }
            if ("/".equals(path) && "GET".equals(method)) {
                Authenticated auth = authenticated(exchange);
                if (auth != null) redirect(exchange, "/dashboard");
                else serveHome(exchange);
                return;
            }
            if ("/login".equals(path) && "GET".equals(method)) {
                sendHtml(exchange, 200, layout("Login", loginPage(""), null));
                return;
            }
            if ("/login".equals(path) && "POST".equals(method)) {
                login(exchange);
                return;
            }
            if ("/register".equals(path) && "GET".equals(method)) {
                sendHtml(exchange, 200, layout("Create account", registerPage(""), null));
                return;
            }
            if ("/register".equals(path) && "POST".equals(method)) {
                register(exchange);
                return;
            }

            Authenticated auth = authenticated(exchange);
            if ("/logout".equals(path) && "POST".equals(method)) {
                requireCsrf(exchange, auth);
                String token = sessionCookie(exchange);
                if (token != null) SESSIONS.remove(token);
                exchange.getResponseHeaders().add("Set-Cookie", "FDSESSION=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax");
                redirect(exchange, "/");
                return;
            }
            if ("/dashboard".equals(path) && "GET".equals(method)) {
                requireAuth(exchange, auth);
                expireDonations();
                User user = auth.user();
                if ("DONOR".equals(user.role())) donorDashboard(exchange, auth);
                else if ("RECEIVER".equals(user.role())) receiverDashboard(exchange, auth);
                else adminDashboard(exchange, auth);
                return;
            }
            if ("/donations/create".equals(path) && "POST".equals(method)) {
                requireRole(exchange, auth, "DONOR");
                requireCsrf(exchange, auth);
                createDonation(exchange, auth.user());
                return;
            }
            if ("/requests/create".equals(path) && "POST".equals(method)) {
                requireRole(exchange, auth, "RECEIVER");
                requireCsrf(exchange, auth);
                createRequest(exchange, auth.user());
                return;
            }
            if (path.matches("/requests/[0-9]+/(accept|reject)") && "POST".equals(method)) {
                requireRole(exchange, auth, "DONOR");
                requireCsrf(exchange, auth);
                handleDonationRequest(exchange, auth.user(), path);
                return;
            }
            if (path.matches("/users/[0-9]+/(block|unblock)") && "POST".equals(method)) {
                requireRole(exchange, auth, "ADMIN");
                requireCsrf(exchange, auth);
                moderateUser(exchange, auth.user(), path);
                return;
            }
            if ("/feedback".equals(path) && "GET".equals(method)) {
                requireRoleEither(exchange, auth, "DONOR", "RECEIVER");
                feedbackPage(exchange, auth);
                return;
            }
            if ("/feedback".equals(path) && "POST".equals(method)) {
                requireRoleEither(exchange, auth, "DONOR", "RECEIVER");
                requireCsrf(exchange, auth);
                submitFeedback(exchange, auth.user());
                return;
            }

            sendHtml(exchange, 404, layout("Not found",
                    "<section class='card'><h1>Page not found</h1><p>The page you requested does not exist.</p><a class='button' href='/'>Go home</a></section>",
                    auth == null ? null : auth.user()));
        } catch (RedirectHandled ignored) {
            // A redirect response has already been sent.
        } catch (IllegalArgumentException exception) {
            sendHtml(exchange, 400, layout("Invalid request", errorCard(exception.getMessage()), currentUserQuietly(exchange)));
        } catch (SQLException exception) {
            exception.printStackTrace(System.err);
            sendHtml(exchange, 500, layout("Database error",
                    errorCard("A database operation failed. Check the server terminal and database connection."),
                    currentUserQuietly(exchange)));
        } catch (Exception exception) {
            exception.printStackTrace(System.err);
            sendHtml(exchange, 500, layout("Server error",
                    errorCard("Something went wrong. Check the server terminal for details."),
                    currentUserQuietly(exchange)));
        } finally {
            exchange.close();
        }
    }

    private static Connection connection() throws SQLException {
        return DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD);
    }

    private static void serveHome(HttpExchange exchange) throws IOException {
        Path file = Path.of("Frontend", "index.html");
        if (!Files.isRegularFile(file)) {
            sendHtml(exchange, 200, layout("Food Donation",
                    "<section class='hero'><p class='eyebrow'>SHARE FOOD. SHARE HOPE.</p><h1>Good food should reach people, not landfills.</h1><p>Connect food donors with people and organisations who need it.</p><a class='button' href='/login'>Sign in</a> <a class='button secondary' href='/register'>Create account</a></section>",
                    null));
            return;
        }
        byte[] data = Files.readAllBytes(file);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(200, data.length);
        exchange.getResponseBody().write(data);
    }

    private static void serveCss(HttpExchange exchange) throws IOException {
        Path file = Path.of("Frontend", "styles.css");
        if (!Files.isRegularFile(file)) {
            exchange.sendResponseHeaders(404, -1);
            return;
        }
        byte[] data = Files.readAllBytes(file);
        exchange.getResponseHeaders().set("Content-Type", "text/css; charset=UTF-8");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(200, data.length);
        exchange.getResponseBody().write(data);
    }

    private static void login(HttpExchange exchange) throws IOException, SQLException {
        Map<String, String> form = form(exchange);
        String email = required(form, "email").toLowerCase();
        String password = required(form, "password");
        try (Connection con = connection();
             PreparedStatement ps = con.prepareStatement(
                     "SELECT user_id, password_hash, is_blocked FROM users WHERE email = ?")) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || !verifyPassword(password, rs.getString("password_hash"))) {
                    sendHtml(exchange, 401, layout("Login", loginPage("Incorrect email or password."), null));
                    return;
                }
                if (rs.getBoolean("is_blocked")) {
                    sendHtml(exchange, 403, layout("Login",
                            loginPage("This account has been blocked. Contact the administrator."), null));
                    return;
                }
                String token = randomToken();
                SESSIONS.put(token, new Session(rs.getLong("user_id"),
                        LocalDateTime.now().plusHours(SESSION_HOURS), randomToken()));
                exchange.getResponseHeaders().add("Set-Cookie",
                        "FDSESSION=" + token + "; Path=/; Max-Age=" + (SESSION_HOURS * 3600) + "; HttpOnly; SameSite=Lax");
                redirect(exchange, "/dashboard");
            }
        }
    }

    private static void register(HttpExchange exchange) throws IOException, SQLException {
        Map<String, String> form = form(exchange);
        String name = required(form, "name");
        String email = required(form, "email").toLowerCase();
        String password = required(form, "password");
        String phone = required(form, "phone");
        String address = required(form, "address");
        String role = required(form, "role").toUpperCase();
        if (name.length() > 100 || email.length() > 255 || phone.length() > 20 || address.length() > 255) {
            throw new IllegalArgumentException("One or more fields exceed the allowed length.");
        }
        if (!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        if (password.length() < 8) throw new IllegalArgumentException("Password must contain at least 8 characters.");
        if (!phone.matches("[+0-9() .-]{7,20}")) throw new IllegalArgumentException("Enter a valid phone number.");
        if (!"DONOR".equals(role) && !"RECEIVER".equals(role)) {
            throw new IllegalArgumentException("Choose Donor or Receiver account type.");
        }

        try (Connection con = connection();
             PreparedStatement ps = con.prepareStatement(
                     "INSERT INTO users (name, email, password_hash, phone, address, role) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, name);
            ps.setString(2, email);
            ps.setString(3, hashPassword(password));
            ps.setString(4, phone);
            ps.setString(5, address);
            ps.setString(6, role);
            ps.executeUpdate();
        } catch (SQLException exception) {
            if (exception.getErrorCode() == 1062) {
                throw new IllegalArgumentException("An account with this email already exists.");
            }
            throw exception;
        }
        sendHtml(exchange, 201, layout("Account created",
                "<section class='card'><div class='success'>Your account has been created.</div><h1>Welcome aboard.</h1><p>You can now sign in and use the platform.</p><a class='button' href='/login'>Sign in</a></section>",
                null));
    }

    private static Authenticated authenticated(HttpExchange exchange) throws SQLException {
        String token = sessionCookie(exchange);
        if (token == null) return null;
        Session session = SESSIONS.get(token);
        if (session == null) return null;
        if (LocalDateTime.now().isAfter(session.expiresAt())) {
            SESSIONS.remove(token);
            return null;
        }
        try (Connection con = connection();
             PreparedStatement ps = con.prepareStatement(
                     "SELECT user_id, name, email, phone, address, role, is_blocked FROM users WHERE user_id = ?")) {
            ps.setLong(1, session.userId());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getBoolean("is_blocked")) {
                    SESSIONS.remove(token);
                    return null;
                }
                User user = new User(rs.getLong("user_id"), rs.getString("name"), rs.getString("email"),
                        rs.getString("phone"), rs.getString("address"), rs.getString("role"), session.csrf());
                return new Authenticated(user, session);
            }
        }
    }

    private static User currentUserQuietly(HttpExchange exchange) {
        try {
            Authenticated auth = authenticated(exchange);
            return auth == null ? null : auth.user();
        } catch (SQLException ignored) {
            return null;
        }
    }

    private static void requireAuth(HttpExchange exchange, Authenticated auth) throws IOException {
        if (auth == null) {
            exchange.getResponseHeaders().add("Set-Cookie",
                    "FDSESSION=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax");
            redirect(exchange, "/login");
        }
    }

    private static void requireRole(HttpExchange exchange, Authenticated auth, String role) throws IOException {
        requireAuth(exchange, auth);
        if (!role.equals(auth.user().role())) {
            sendHtml(exchange, 403, layout("Access denied",
                    errorCard("You do not have permission to access this page."), auth.user()));
            throw new RedirectHandled();
        }
    }

    private static void requireRoleEither(HttpExchange exchange, Authenticated auth,
                                          String first, String second) throws IOException {
        requireAuth(exchange, auth);
        if (!first.equals(auth.user().role()) && !second.equals(auth.user().role())) {
            sendHtml(exchange, 403, layout("Access denied",
                    errorCard("You do not have permission to access this page."), auth.user()));
            throw new RedirectHandled();
        }
    }

    private static void requireCsrf(HttpExchange exchange, Authenticated auth) throws IOException {
        requireAuth(exchange, auth);
        Map<String, String> values = form(exchange);
        if (auth == null || !constantTimeEquals(auth.session().csrf(), values.get("csrf"))) {
            sendHtml(exchange, 403, layout("Invalid request",
                    errorCard("The form expired. Reload the page and try again."),
                    auth == null ? null : auth.user()));
            throw new RedirectHandled();
        }
        exchange.setAttribute("form", values);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> currentForm(HttpExchange exchange) {
        return (Map<String, String>) exchange.getAttribute("form");
    }

    private static void expireDonations() throws SQLException {
        try (Connection con = connection()) {
            con.setAutoCommit(false);
            try (Statement st = con.createStatement()) {
                st.executeUpdate("UPDATE food_donations SET status='EXPIRED' WHERE expiry_time <= NOW() AND status IN ('AVAILABLE','REQUESTED')");
                st.executeUpdate("UPDATE donation_requests r JOIN food_donations d ON d.donation_id=r.donation_id SET r.status='REJECTED' WHERE d.status='EXPIRED' AND r.status='PENDING'");
                con.commit();
            } catch (SQLException exception) {
                con.rollback();
                throw exception;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    private static void donorDashboard(HttpExchange exchange, Authenticated auth)
            throws SQLException, IOException {
        User user = auth.user();
        StringBuilder body = new StringBuilder();
        body.append("<section class='page-heading'><div><p class='eyebrow'>DONOR WORKSPACE</p><h1>Welcome, ")
                .append(esc(user.name())).append(".</h1><p>Share surplus food and manage requests from receivers.</p></div><a class='button secondary' href='/feedback'>Give feedback</a></section>");
        body.append("<section class='card'><h2>Post a food donation</h2><form class='form-grid' method='post' action='/donations/create'>")
                .append(hiddenCsrf(auth))
                .append(input("Food name", "foodName", "text", true, "e.g. Fresh vegetable meals"))
                .append("<label>Category<select name='foodCategory' required><option value='Veg'>Vegetarian</option><option value='Non-veg'>Non-vegetarian</option></select></label>")
                .append(input("Quantity (servings / kg)", "quantity", "number", true, "1", "min='0.01' step='0.01'"))
                .append(input("Prepared date and time", "preparedTime", "datetime-local", true, ""))
                .append(input("Use before", "expiryTime", "datetime-local", true, ""))
                .append(input("Pickup location", "location", "text", true, "Area, city"))
                .append("<div class='form-actions'><button class='button' type='submit'>Publish donation</button></div></form></section>");

        body.append("<section class='card'><h2>Your donations</h2>");
        try (Connection con = connection(); PreparedStatement ps = con.prepareStatement(
                "SELECT donation_id, food_name, food_category, quantity, expiry_time, location, status FROM food_donations WHERE donor_id = ? ORDER BY donation_id DESC")) {
            ps.setLong(1, user.id());
            try (ResultSet rs = ps.executeQuery()) {
                body.append("<div class='table-wrap'><table><thead><tr><th>Food</th><th>Quantity</th><th>Pickup</th><th>Expiry</th><th>Status</th></tr></thead><tbody>");
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    body.append("<tr><td><strong>").append(esc(rs.getString("food_name")))
                            .append("</strong><small>").append(esc(rs.getString("food_category")))
                            .append("</small></td><td>").append(esc(rs.getBigDecimal("quantity").stripTrailingZeros().toPlainString()))
                            .append("</td><td>").append(esc(rs.getString("location"))).append("</td><td>")
                            .append(date(rs.getTimestamp("expiry_time"))).append("</td><td>")
                            .append(status(rs.getString("status"))).append("</td></tr>");
                }
                if (!any) body.append("<tr><td colspan='5' class='empty'>No donations yet. Add your first donation above.</td></tr>");
                body.append("</tbody></table></div>");
            }
        }
        body.append("</section><section class='card'><h2>Incoming requests</h2>");
        try (Connection con = connection(); PreparedStatement ps = con.prepareStatement(
                "SELECT r.request_id, r.status AS request_status, r.request_date, d.food_name, u.name AS receiver_name, u.phone AS receiver_phone FROM donation_requests r JOIN food_donations d ON d.donation_id = r.donation_id JOIN users u ON u.user_id = r.receiver_id WHERE d.donor_id = ? ORDER BY r.request_date DESC")) {
            ps.setLong(1, user.id());
            try (ResultSet rs = ps.executeQuery()) {
                body.append("<div class='table-wrap'><table><thead><tr><th>Food</th><th>Receiver</th><th>Contact</th><th>Requested</th><th>Status / action</th></tr></thead><tbody>");
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    body.append("<tr><td>").append(esc(rs.getString("food_name"))).append("</td><td>")
                            .append(esc(rs.getString("receiver_name"))).append("</td><td>")
                            .append(esc(rs.getString("receiver_phone"))).append("</td><td>")
                            .append(date(rs.getTimestamp("request_date"))).append("</td><td>")
                            .append(status(rs.getString("request_status")));
                    if ("PENDING".equals(rs.getString("request_status"))) {
                        body.append("<div class='actions'>")
                                .append(actionForm("/requests/" + rs.getLong("request_id") + "/accept", auth, "Accept", "button small"))
                                .append(actionForm("/requests/" + rs.getLong("request_id") + "/reject", auth, "Reject", "button danger small"))
                                .append("</div>");
                    }
                    body.append("</td></tr>");
                }
                if (!any) body.append("<tr><td colspan='5' class='empty'>No receiver requests yet.</td></tr>");
                body.append("</tbody></table></div>");
            }
        }
        body.append("</section>");
        sendHtml(exchange, 200, layout("Donor dashboard", body.toString(), user));
    }

    private static void receiverDashboard(HttpExchange exchange, Authenticated auth)
            throws SQLException, IOException {
        User user = auth.user();
        String location = queryParam(exchange, "location");
        StringBuilder body = new StringBuilder();
        body.append("<section class='page-heading'><div><p class='eyebrow'>RECEIVER WORKSPACE</p><h1>Find food near you.</h1><p>Browse available donations and request what your organisation needs.</p></div><a class='button secondary' href='/feedback'>Give feedback</a></section>");
        body.append("<section class='card'><div class='section-title'><h2>Available donations</h2><form class='search-form' method='get' action='/dashboard'><input name='location' type='search' value='")
                .append(esc(location == null ? "" : location)).append("' placeholder='Search by location'><button class='button secondary' type='submit'>Search</button></form></div>");
        String sql = "SELECT d.donation_id, d.food_name, d.food_category, d.quantity, d.expiry_time, d.location, u.name AS donor_name, u.phone AS donor_phone FROM food_donations d JOIN users u ON u.user_id = d.donor_id WHERE d.status IN ('AVAILABLE','REQUESTED') AND d.expiry_time > NOW() AND d.donor_id <> ?";
        if (location != null && !location.isBlank()) sql += " AND d.location LIKE ?";
        sql += " ORDER BY d.expiry_time ASC";
        try (Connection con = connection(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, user.id());
            if (location != null && !location.isBlank()) ps.setString(2, "%" + location.trim() + "%");
            try (ResultSet rs = ps.executeQuery()) {
                body.append("<div class='food-grid'>");
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    body.append("<article class='food-card'><div class='food-card-top'><span class='tag'>")
                            .append(esc(rs.getString("food_category"))).append("</span><span class='muted'>#")
                            .append(rs.getLong("donation_id")).append("</span></div><h3>")
                            .append(esc(rs.getString("food_name"))).append("</h3><p><strong>Quantity:</strong> ")
                            .append(esc(rs.getBigDecimal("quantity").stripTrailingZeros().toPlainString()))
                            .append(" servings / kg</p><p><strong>Pickup:</strong> ").append(esc(rs.getString("location")))
                            .append("</p><p><strong>Donor:</strong> ").append(esc(rs.getString("donor_name")))
                            .append(" · ").append(esc(rs.getString("donor_phone"))).append("</p><p><strong>Use before:</strong> ")
                            .append(date(rs.getTimestamp("expiry_time"))).append("</p><form method='post' action='/requests/create'>")
                            .append(hiddenCsrf(auth)).append("<input type='hidden' name='donationId' value='")
                            .append(rs.getLong("donation_id")).append("'><button class='button' type='submit'>Request this food</button></form></article>");
                }
                if (!any) body.append("<div class='empty-panel'>No available donations found. Try another location or check again later.</div>");
                body.append("</div>");
            }
        }
        body.append("</section><section class='card'><h2>Your requests</h2>");
        try (Connection con = connection(); PreparedStatement ps = con.prepareStatement(
                "SELECT r.status, r.request_date, d.food_name, d.location FROM donation_requests r JOIN food_donations d ON d.donation_id = r.donation_id WHERE r.receiver_id = ? ORDER BY r.request_date DESC")) {
            ps.setLong(1, user.id());
            try (ResultSet rs = ps.executeQuery()) {
                body.append("<div class='table-wrap'><table><thead><tr><th>Food</th><th>Pickup</th><th>Requested</th><th>Status</th></tr></thead><tbody>");
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    body.append("<tr><td>").append(esc(rs.getString("food_name"))).append("</td><td>")
                            .append(esc(rs.getString("location"))).append("</td><td>")
                            .append(date(rs.getTimestamp("request_date"))).append("</td><td>")
                            .append(status(rs.getString("status"))).append("</td></tr>");
                }
                if (!any) body.append("<tr><td colspan='4' class='empty'>You have not requested any donations.</td></tr>");
                body.append("</tbody></table></div>");
            }
        }
        body.append("</section>");
        sendHtml(exchange, 200, layout("Receiver dashboard", body.toString(), user));
    }

    private static void adminDashboard(HttpExchange exchange, Authenticated auth)
            throws SQLException, IOException {
        StringBuilder body = new StringBuilder();
        body.append("<section class='page-heading'><div><p class='eyebrow'>ADMINISTRATION</p><h1>Platform overview</h1><p>Review accounts, donations, requests and user feedback.</p></div></section>");
        try (Connection con = connection(); Statement st = con.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT (SELECT COUNT(*) FROM users) AS users, (SELECT COUNT(*) FROM food_donations) AS donations, (SELECT COUNT(*) FROM donation_requests) AS requests, (SELECT COUNT(*) FROM feedback) AS feedback")) {
            if (rs.next()) body.append("<section class='stats-grid'><div class='stat'><span>Users</span><strong>")
                    .append(rs.getInt("users")).append("</strong></div><div class='stat'><span>Donations</span><strong>")
                    .append(rs.getInt("donations")).append("</strong></div><div class='stat'><span>Requests</span><strong>")
                    .append(rs.getInt("requests")).append("</strong></div><div class='stat'><span>Feedback</span><strong>")
                    .append(rs.getInt("feedback")).append("</strong></div></section>");
        }
        body.append("<section class='card'><h2>Manage users</h2>");
        try (Connection con = connection(); Statement st = con.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT user_id, name, email, phone, role, is_blocked FROM users ORDER BY user_id DESC")) {
            body.append("<div class='table-wrap'><table><thead><tr><th>Name</th><th>Email</th><th>Phone</th><th>Role</th><th>Account</th><th>Action</th></tr></thead><tbody>");
            while (rs.next()) {
                long id = rs.getLong("user_id");
                boolean blocked = rs.getBoolean("is_blocked");
                body.append("<tr><td>").append(esc(rs.getString("name"))).append("</td><td>")
                        .append(esc(rs.getString("email"))).append("</td><td>").append(esc(rs.getString("phone")))
                        .append("</td><td>").append(esc(rs.getString("role"))).append("</td><td>")
                        .append(blocked ? status("BLOCKED") : status("ACTIVE")).append("</td><td>");
                if (!"ADMIN".equals(rs.getString("role")) && id != auth.user().id()) {
                    body.append(actionForm("/users/" + id + (blocked ? "/unblock" : "/block"), auth,
                            blocked ? "Unblock" : "Block", blocked ? "button small" : "button danger small"));
                } else body.append("<span class='muted'>—</span>");
                body.append("</td></tr>");
            }
            body.append("</tbody></table></div>");
        }
        body.append("</section><section class='card'><h2>Recent donations</h2>");
        try (Connection con = connection(); Statement st = con.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT d.food_name, d.quantity, d.location, d.status, u.name AS donor FROM food_donations d JOIN users u ON u.user_id=d.donor_id ORDER BY d.donation_id DESC LIMIT 50")) {
            body.append("<div class='table-wrap'><table><thead><tr><th>Food</th><th>Donor</th><th>Quantity</th><th>Location</th><th>Status</th></tr></thead><tbody>");
            boolean any = false;
            while (rs.next()) {
                any = true;
                body.append("<tr><td>").append(esc(rs.getString("food_name"))).append("</td><td>")
                        .append(esc(rs.getString("donor"))).append("</td><td>")
                        .append(esc(rs.getBigDecimal("quantity").stripTrailingZeros().toPlainString()))
                        .append("</td><td>").append(esc(rs.getString("location"))).append("</td><td>")
                        .append(status(rs.getString("status"))).append("</td></tr>");
            }
            if (!any) body.append("<tr><td colspan='5' class='empty'>No donations yet.</td></tr>");
            body.append("</tbody></table></div>");
        }
        body.append("</section><section class='card'><h2>Recent requests</h2>");
        try (Connection con = connection(); Statement st = con.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT d.food_name, receiver.name AS receiver, donor.name AS donor, r.status, r.request_date FROM donation_requests r JOIN food_donations d ON d.donation_id=r.donation_id JOIN users receiver ON receiver.user_id=r.receiver_id JOIN users donor ON donor.user_id=d.donor_id ORDER BY r.request_date DESC LIMIT 50")) {
            body.append("<div class='table-wrap'><table><thead><tr><th>Food</th><th>Receiver</th><th>Donor</th><th>Requested</th><th>Status</th></tr></thead><tbody>");
            boolean any = false;
            while (rs.next()) {
                any = true;
                body.append("<tr><td>").append(esc(rs.getString("food_name"))).append("</td><td>")
                        .append(esc(rs.getString("receiver"))).append("</td><td>")
                        .append(esc(rs.getString("donor"))).append("</td><td>")
                        .append(date(rs.getTimestamp("request_date"))).append("</td><td>")
                        .append(status(rs.getString("status"))).append("</td></tr>");
            }
            if (!any) body.append("<tr><td colspan='5' class='empty'>No requests yet.</td></tr>");
            body.append("</tbody></table></div>");
        }
        body.append("</section><section class='card'><h2>User feedback</h2>");
        try (Connection con = connection(); Statement st = con.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT f.rating, f.message, u.name, u.role FROM feedback f JOIN users u ON u.user_id=f.user_id ORDER BY f.feedback_id DESC LIMIT 50")) {
            body.append("<div class='feedback-list'>");
            boolean any = false;
            while (rs.next()) {
                any = true;
                body.append("<article class='feedback-item'><div><strong>").append(esc(rs.getString("name")))
                        .append("</strong><span class='muted'> · ").append(esc(rs.getString("role")))
                        .append(" · ").append(rs.getInt("rating")).append("/5</span></div><p>")
                        .append(esc(rs.getString("message"))).append("</p></article>");
            }
            if (!any) body.append("<p class='empty'>No feedback has been submitted.</p>");
            body.append("</div>");
        }
        body.append("</section>");
        sendHtml(exchange, 200, layout("Admin dashboard", body.toString(), auth.user()));
    }

    private static void createDonation(HttpExchange exchange, User donor) throws Exception {
        Map<String, String> form = currentForm(exchange);
        String name = required(form, "foodName");
        String category = required(form, "foodCategory");
        String location = required(form, "location");
        if (name.length() > 150 || location.length() > 255) {
            throw new IllegalArgumentException("Food name or location is too long.");
        }
        if (!"Veg".equals(category) && !"Non-veg".equals(category)) {
            throw new IllegalArgumentException("Choose a valid food category.");
        }
        java.math.BigDecimal quantity;
        try { quantity = new java.math.BigDecimal(required(form, "quantity")); }
        catch (NumberFormatException exception) { throw new IllegalArgumentException("Enter a valid quantity."); }
        if (quantity.signum() <= 0 || quantity.scale() > 2) {
            throw new IllegalArgumentException("Quantity must be positive and may have at most 2 decimal places.");
        }
        LocalDateTime prepared = parseDateTime(required(form, "preparedTime"));
        LocalDateTime expiry = parseDateTime(required(form, "expiryTime"));
        if (!expiry.isAfter(prepared)) throw new IllegalArgumentException("Expiry time must be later than preparation time.");
        if (!expiry.isAfter(LocalDateTime.now())) throw new IllegalArgumentException("Expiry time must be in the future.");
        try (Connection con = connection(); PreparedStatement ps = con.prepareStatement(
                "INSERT INTO food_donations (donor_id, food_name, food_category, quantity, prepared_time, expiry_time, location) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            ps.setLong(1, donor.id());
            ps.setString(2, name);
            ps.setString(3, category);
            ps.setBigDecimal(4, quantity);
            ps.setTimestamp(5, Timestamp.valueOf(prepared));
            ps.setTimestamp(6, Timestamp.valueOf(expiry));
            ps.setString(7, location);
            ps.executeUpdate();
        }
        redirect(exchange, "/dashboard");
    }

    private static void createRequest(HttpExchange exchange, User receiver) throws Exception {
        Map<String, String> form = currentForm(exchange);
        long donationId = positiveLong(required(form, "donationId"), "Donation ID");
        try (Connection con = connection()) {
            con.setAutoCommit(false);
            try {
                long donorId;
                String donationStatus;
                Timestamp expiry;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT donor_id, status, expiry_time FROM food_donations WHERE donation_id = ? FOR UPDATE")) {
                    ps.setLong(1, donationId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Donation not found.");
                        donorId = rs.getLong("donor_id");
                        donationStatus = rs.getString("status");
                        expiry = rs.getTimestamp("expiry_time");
                    }
                }
                if (donorId == receiver.id()) throw new IllegalArgumentException("You cannot request your own donation.");
                if (!expiry.toLocalDateTime().isAfter(LocalDateTime.now())) {
                    throw new IllegalArgumentException("This donation has expired.");
                }
                if (!"AVAILABLE".equals(donationStatus) && !"REQUESTED".equals(donationStatus)) {
                    throw new IllegalArgumentException("This donation is no longer open for requests.");
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO donation_requests (donation_id, receiver_id) VALUES (?, ?)")) {
                    ps.setLong(1, donationId);
                    ps.setLong(2, receiver.id());
                    ps.executeUpdate();
                }
                if ("AVAILABLE".equals(donationStatus)) {
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE food_donations SET status='REQUESTED' WHERE donation_id=?")) {
                        ps.setLong(1, donationId);
                        ps.executeUpdate();
                    }
                }
                con.commit();
            } catch (Exception exception) {
                con.rollback();
                if (exception instanceof SQLException sql && sql.getErrorCode() == 1062) {
                    throw new IllegalArgumentException("You have already requested this donation.");
                }
                throw exception;
            } finally {
                con.setAutoCommit(true);
            }
        }
        redirect(exchange, "/dashboard");
    }

    private static void handleDonationRequest(HttpExchange exchange, User donor, String path) throws Exception {
        String[] parts = path.split("/");
        long requestId = positiveLong(parts[2], "Request ID");
        boolean accept = "accept".equals(parts[3]);
        try (Connection con = connection()) {
            con.setAutoCommit(false);
            try {
                long donationId;
                String requestStatus;
                LocalDateTime expiryTime;
                String donationStatus;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT r.donation_id, r.status, d.expiry_time, d.status AS donation_status FROM donation_requests r JOIN food_donations d ON d.donation_id=r.donation_id WHERE r.request_id=? AND d.donor_id=? FOR UPDATE")) {
                    ps.setLong(1, requestId);
                    ps.setLong(2, donor.id());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Request not found for your donations.");
                        donationId = rs.getLong("donation_id");
                        requestStatus = rs.getString("status");
                        expiryTime = rs.getTimestamp("expiry_time").toLocalDateTime();
                        donationStatus = rs.getString("donation_status");
                    }
                }
                if (!"PENDING".equals(requestStatus)) {
                    throw new IllegalArgumentException("This request has already been processed.");
                }
                if (accept && (!expiryTime.isAfter(LocalDateTime.now()) || "EXPIRED".equals(donationStatus))) {
                    throw new IllegalArgumentException("This donation has expired and cannot be accepted.");
                }
                if (accept) {
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE donation_requests SET status='ACCEPTED' WHERE request_id=?")) {
                        ps.setLong(1, requestId);
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE donation_requests SET status='REJECTED' WHERE donation_id=? AND request_id<>? AND status='PENDING'")) {
                        ps.setLong(1, donationId);
                        ps.setLong(2, requestId);
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE food_donations SET status='COMPLETED' WHERE donation_id=?")) {
                        ps.setLong(1, donationId);
                        ps.executeUpdate();
                    }
                } else {
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE donation_requests SET status='REJECTED' WHERE request_id=?")) {
                        ps.setLong(1, requestId);
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = con.prepareStatement(
                            "SELECT COUNT(*) FROM donation_requests WHERE donation_id=? AND status='PENDING'")) {
                        ps.setLong(1, donationId);
                        try (ResultSet rs = ps.executeQuery()) {
                            rs.next();
                            if (rs.getInt(1) == 0) {
                                try (PreparedStatement update = con.prepareStatement(
                                        "UPDATE food_donations SET status='AVAILABLE' WHERE donation_id=? AND status='REQUESTED'")) {
                                    update.setLong(1, donationId);
                                    update.executeUpdate();
                                }
                            }
                        }
                    }
                }
                con.commit();
            } catch (Exception exception) {
                con.rollback();
                throw exception;
            } finally {
                con.setAutoCommit(true);
            }
        }
        redirect(exchange, "/dashboard");
    }

    private static void moderateUser(HttpExchange exchange, User admin, String path) throws Exception {
        String[] parts = path.split("/");
        long userId = positiveLong(parts[2], "User ID");
        if (userId == admin.id()) {
            throw new IllegalArgumentException("You cannot block your own administrator account.");
        }
        boolean block = "block".equals(parts[3]);
        try (Connection con = connection(); PreparedStatement ps = con.prepareStatement(
                "UPDATE users SET is_blocked=? WHERE user_id=? AND role IN ('DONOR','RECEIVER')")) {
            ps.setBoolean(1, block);
            ps.setLong(2, userId);
            if (ps.executeUpdate() == 0) {
                throw new IllegalArgumentException("Donor or receiver account not found.");
            }
        }
        redirect(exchange, "/dashboard");
    }

    private static void feedbackPage(HttpExchange exchange, Authenticated auth)
            throws SQLException, IOException {
        StringBuilder body = new StringBuilder(
                "<section class='page-heading'><div><p class='eyebrow'>YOUR VOICE MATTERS</p><h1>Feedback</h1><p>Tell us how the food donation platform can improve.</p></div></section><section class='card'><h2>Send feedback</h2><form method='post' action='/feedback' class='stack-form'>")
                .append(hiddenCsrf(auth))
                .append("<label>Rating<select name='rating' required><option value='5'>5 - Excellent</option><option value='4'>4 - Good</option><option value='3'>3 - Average</option><option value='2'>2 - Poor</option><option value='1'>1 - Very poor</option></select></label><label>Your message<textarea name='message' rows='4' maxlength='2000' required></textarea></label><button class='button' type='submit'>Submit feedback</button></form></section><section class='card'><h2>Your previous feedback</h2>");
        try (Connection con = connection(); PreparedStatement ps = con.prepareStatement(
                "SELECT rating, message FROM feedback WHERE user_id=? ORDER BY feedback_id DESC")) {
            ps.setLong(1, auth.user().id());
            try (ResultSet rs = ps.executeQuery()) {
                body.append("<div class='feedback-list'>");
                boolean any = false;
                while (rs.next()) {
                    any = true;
                    body.append("<article class='feedback-item'><strong>Rating: ").append(rs.getInt("rating"))
                            .append("/5</strong><p>").append(esc(rs.getString("message"))).append("</p></article>");
                }
                if (!any) body.append("<p class='empty'>No feedback submitted yet.</p>");
                body.append("</div>");
            }
        }
        body.append("</section>");
        sendHtml(exchange, 200, layout("Feedback", body.toString(), auth.user()));
    }

    private static void submitFeedback(HttpExchange exchange, User user) throws Exception {
        Map<String, String> form = currentForm(exchange);
        String message = required(form, "message");
        int rating;
        try {
            rating = Integer.parseInt(required(form, "rating"));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Choose a rating between 1 and 5.");
        }
        if (rating < 1 || rating > 5 || message.length() > 2000) {
            throw new IllegalArgumentException("Feedback must have a rating from 1 to 5 and a message under 2000 characters.");
        }
        try (Connection con = connection(); PreparedStatement ps = con.prepareStatement(
                "INSERT INTO feedback (user_id, message, rating) VALUES (?, ?, ?)")) {
            ps.setLong(1, user.id());
            ps.setString(2, message);
            ps.setInt(3, rating);
            ps.executeUpdate();
        }
        redirect(exchange, "/feedback");
    }

    private static String loginPage(String error) {
        return "<section class='auth-wrap'><div class='auth-card'><p class='eyebrow'>WELCOME BACK</p><h1>Sign in</h1><p class='muted'>Access your food donation workspace.</p>"
                + (error.isBlank() ? "" : "<div class='error'>" + esc(error) + "</div>")
                + "<form method='post' action='/login' class='stack-form'><label>Email address<input type='email' name='email' autocomplete='email' required></label><label>Password<input type='password' name='password' autocomplete='current-password' required></label><button class='button full' type='submit'>Sign in</button></form><p class='auth-foot'>New here? <a href='/register'>Create an account</a></p></div></section>";
    }

    private static String registerPage(String error) {
        return "<section class='auth-wrap'><div class='auth-card wide'><p class='eyebrow'>JOIN THE COMMUNITY</p><h1>Create account</h1><p class='muted'>Register as a food donor or receiver.</p>"
                + (error.isBlank() ? "" : "<div class='error'>" + esc(error) + "</div>")
                + "<form method='post' action='/register' class='form-grid'><label>Full name<input name='name' maxlength='100' required></label><label>Email address<input type='email' name='email' maxlength='255' required></label><label>Password<input type='password' name='password' minlength='8' required></label><label>Phone number<input name='phone' maxlength='20' required></label><label class='span-two'>Address<input name='address' maxlength='255' required></label><label>Account type<select name='role' required><option value='DONOR'>Food donor</option><option value='RECEIVER'>Food receiver / NGO</option></select></label><div class='form-actions'><button class='button' type='submit'>Create account</button></div></form><p class='auth-foot'>Already registered? <a href='/login'>Sign in</a></p></div></section>";
    }

    private static String layout(String title, String content, User user) {
        StringBuilder html = new StringBuilder(
                "<!doctype html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'><meta name='theme-color' content='#f7f8f5'><title>")
                .append(esc(title)).append(" · ShareBite</title><link rel='stylesheet' href='/styles.css'></head><body>");
        html.append("<header class='topbar'><a class='brand' href='/'><span class='brand-mark'>S</span><span>ShareBite<small>Food Donation Network</small></span></a><nav>");
        if (user == null) html.append("<a href='/login'>Sign in</a><a class='nav-cta' href='/register'>Get started</a>");
        else html.append("<a href='/dashboard'>Dashboard</a>");
        html.append("</nav></header><main class='container'>");
        if (user != null) {
            html.append("<div class='user-strip'><span>Signed in as <strong>").append(esc(user.name()))
                    .append("</strong> · ").append(esc(user.role()))
                    .append("</span><form method='post' action='/logout'><input type='hidden' name='csrf' value='")
                    .append(esc(user.csrf())).append("'><button class='link-button' type='submit'>Sign out</button></form></div>");
        }
        html.append(content).append("</main><footer><span>ShareBite · Reduce food waste. Share good.</span><span>Built with Java, JDBC and MySQL</span></footer></body></html>");
        return html.toString();
    }

    private static String hiddenCsrf(Authenticated auth) {
        return "<input type='hidden' name='csrf' value='" + esc(auth.session().csrf()) + "'>";
    }

    private static String actionForm(String path, Authenticated auth, String label, String css) {
        return "<form class='inline-form' method='post' action='" + esc(path) + "'>" + hiddenCsrf(auth)
                + "<button class='" + css + "' type='submit'>" + esc(label) + "</button></form>";
    }

    private static String input(String label, String name, String type, boolean required, String placeholder) {
        return input(label, name, type, required, placeholder, "");
    }

    private static String input(String label, String name, String type, boolean required,
                                String placeholder, String extra) {
        return "<label>" + esc(label) + "<input type='" + esc(type) + "' name='" + esc(name)
                + "' placeholder='" + esc(placeholder) + "' " + (required ? "required " : "")
                + extra + "></label>";
    }

    private static String errorCard(String message) {
        return "<section class='card'><div class='error'>" + esc(message)
                + "</div><p><a href='/dashboard'>Return to dashboard</a></p></section>";
    }

    private static String status(String value) {
        return "<span class='status status-" + esc(value.toLowerCase()) + "'>" + esc(value) + "</span>";
    }

    private static String date(Timestamp value) {
        return value == null ? "—" : esc(value.toLocalDateTime().format(DATE_TIME));
    }

    private static String esc(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static void sendHtml(HttpExchange exchange, int code, String html) throws IOException {
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
        exchange.sendResponseHeaders(code, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(303, -1);
        throw new RedirectHandled();
    }

    private static Map<String, String> form(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null
                || !contentType.toLowerCase().startsWith("application/x-www-form-urlencoded")) {
            throw new IllegalArgumentException("Submit the form using a browser.");
        }
        byte[] bytes = exchange.getRequestBody().readNBytes(16_385);
        if (bytes.length > 16_384) throw new IllegalArgumentException("Form is too large.");
        String encoded = new String(bytes, StandardCharsets.UTF_8);
        Map<String, String> values = new HashMap<>();
        if (encoded.isBlank()) return values;
        for (String pair : encoded.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = parts.length == 2 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            if (values.putIfAbsent(key, value) != null) {
                throw new IllegalArgumentException("Duplicate form field: " + key);
            }
        }
        return values;
    }

    private static String queryParam(HttpExchange exchange, String wanted) {
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null) return null;
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            if (wanted.equals(URLDecoder.decode(parts[0], StandardCharsets.UTF_8))) {
                return parts.length == 2 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            }
        }
        return null;
    }

    private static String required(Map<String, String> form, String key) {
        String value = form.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Please fill in " + key + ".");
        }
        return value.trim();
    }

    private static long positiveLong(String value, String label) {
        try {
            long result = Long.parseLong(value);
            if (result > 0) return result;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException(label + " must be a positive number.");
    }

    private static LocalDateTime parseDateTime(String value) {
        try {
            return LocalDateTime.parse(value);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Enter a valid date and time.");
        }
    }

    private static String sessionCookie(HttpExchange exchange) {
        String cookie = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookie == null) return null;
        for (String item : cookie.split(";")) {
            String part = item.trim();
            if (part.startsWith("FDSESSION=")) return part.substring("FDSESSION=".length());
        }
        return null;
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hashPassword(String password) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[] hash = pbkdf2(password.toCharArray(), salt, PASSWORD_ITERATIONS);
        return "PBKDF2$" + PASSWORD_ITERATIONS + "$" + Base64.getEncoder().encodeToString(salt)
                + "$" + Base64.getEncoder().encodeToString(hash);
    }

    private static boolean verifyPassword(String password, String encoded) {
        try {
            String[] parts = encoded.split("\\$");
            if (parts.length != 4 || !"PBKDF2".equals(parts[0])) return false;
            int iterations = Integer.parseInt(parts[1]);
            if (iterations < 100_000 || iterations > 1_000_000) return false;
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            byte[] actual = pbkdf2(password.toCharArray(), salt, iterations);
            return java.security.MessageDigest.isEqual(expected, actual);
        } catch (Exception exception) {
            return false;
        }
    }

    private static byte[] pbkdf2(char[] password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception exception) {
            throw new IllegalStateException("Password hashing is unavailable.", exception);
        } finally {
            spec.clearPassword();
            java.util.Arrays.fill(password, '\0');
        }
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) return false;
        return java.security.MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private record User(long id, String name, String email, String phone,
                        String address, String role, String csrf) { }
    private record Session(long userId, LocalDateTime expiresAt, String csrf) { }
    private record Authenticated(User user, Session session) { }

    private static final class RedirectHandled extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}