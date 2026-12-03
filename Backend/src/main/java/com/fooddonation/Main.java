package com.fooddonation;

import com.fooddonation.controllers.AuthController;
import com.fooddonation.controllers.AdminController;
import com.fooddonation.controllers.DonorController;
import com.fooddonation.controllers.ReceiverController;
import com.fooddonation.controllers.FeedbackController;
import com.fooddonation.controllers.AuthLogoutController;
import com.fooddonation.controllers.AuthMeController;
import com.fooddonation.controllers.HealthController;
import com.fooddonation.controllers.FrontendController;
import com.fooddonation.dao.UserDao;
import com.fooddonation.dao.FoodDonationDao;
import com.fooddonation.dao.DonationRequestDao;
import com.fooddonation.dao.CategoryDao;
import com.fooddonation.dao.FeedbackDao;
import com.fooddonation.dao.impl.UserDaoImpl;
import com.fooddonation.dao.impl.FoodDonationDaoImpl;
import com.fooddonation.dao.impl.DonationRequestDaoImpl;
import com.fooddonation.dao.impl.CategoryDaoImpl;
import com.fooddonation.dao.impl.FeedbackDaoImpl;
import com.fooddonation.middleware.AuthMiddleware;
import com.fooddonation.models.enums.UserRole;
import com.fooddonation.services.AuthService;
import com.fooddonation.services.AdminService;
import com.fooddonation.services.DonorService;
import com.fooddonation.services.ReceiverService;
import com.fooddonation.services.FeedbackService;
import com.fooddonation.util.DatabaseConnection;
import com.fooddonation.util.TokenService;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.Executors;

/** Application entry point for the Core Java HTTP server. */
public class Main {
    private static final int DEFAULT_PORT = 8080;
    private static final Set<UserRole> ALL_ROLES =
            Set.of(UserRole.DONOR, UserRole.RECEIVER, UserRole.ADMIN);
    private static final Set<UserRole> FEEDBACK_ROLES =
            Set.of(UserRole.DONOR, UserRole.RECEIVER);

    public static void main(String[] args) throws IOException {
        int port = readPort();
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

        TokenService tokenService = new TokenService();
        UserDao userDao = new UserDaoImpl();
        AuthService authService = new AuthService(
                DatabaseConnection::getConnection, userDao, tokenService);

        server.createContext("/api/health", new HealthController());
        server.createContext("/api/auth", new AuthController(authService));
        server.createContext("/api/auth/me", new AuthMiddleware(
                tokenService, userDao, DatabaseConnection::getConnection,
                ALL_ROLES, new AuthMeController()));
        server.createContext("/api/auth/logout", new AuthMiddleware(
                tokenService, userDao, DatabaseConnection::getConnection,
                ALL_ROLES, new AuthLogoutController(tokenService)));

        FoodDonationDao foodDonationDao = new FoodDonationDaoImpl();
        DonationRequestDao donationRequestDao = new DonationRequestDaoImpl();
        CategoryDao categoryDao = new CategoryDaoImpl();
        DonorService donorService = new DonorService(DatabaseConnection::getConnection,
                foodDonationDao, donationRequestDao, categoryDao);
        server.createContext("/api/donor", new AuthMiddleware(
                tokenService, userDao, DatabaseConnection::getConnection,
                Set.of(UserRole.DONOR), new DonorController(donorService)));

        ReceiverService receiverService = new ReceiverService(DatabaseConnection::getConnection,
                foodDonationDao, donationRequestDao);
        server.createContext("/api/receiver", new AuthMiddleware(
                tokenService, userDao, DatabaseConnection::getConnection,
                Set.of(UserRole.RECEIVER), new ReceiverController(receiverService)));

        FeedbackDao feedbackDao = new FeedbackDaoImpl();
        FeedbackService feedbackService = new FeedbackService(
                DatabaseConnection::getConnection, feedbackDao);
        server.createContext("/api/feedback", new AuthMiddleware(
                tokenService, userDao, DatabaseConnection::getConnection,
                FEEDBACK_ROLES, new FeedbackController(feedbackService)));

        AdminService adminService = new AdminService(DatabaseConnection::getConnection,
                userDao, foodDonationDao, donationRequestDao, feedbackDao);
        server.createContext("/api/admin", new AuthMiddleware(
                tokenService, userDao, DatabaseConnection::getConnection,
                Set.of(UserRole.ADMIN), new AdminController(adminService)));

        // The "/" context is the fallback; the more specific /api contexts above take precedence.
        server.createContext("/", new FrontendController(resolveFrontendDirectory()));

        server.setExecutor(Executors.newFixedThreadPool(
                Math.max(2, Runtime.getRuntime().availableProcessors())));
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("Stopping Food Donation server...");
            server.stop(1);
        }));

        server.start();
        System.out.println("Food Donation server running at http://localhost:" + port);
        System.out.println("Frontend: http://localhost:" + port + "/");
        System.out.println("Health endpoint: http://localhost:" + port + "/api/health");
        System.out.println("Donor endpoints: /api/donor/donations and /api/donor/history");
        System.out.println("Receiver endpoints: /api/receiver/donations and /api/receiver/requests");
        System.out.println("Feedback endpoints: POST /api/feedback, GET /api/feedback/mine");
        System.out.println("Admin endpoints: /api/admin/dashboard and /api/admin/users");
        System.out.println("Auth endpoints: /api/auth/register, /api/auth/login");
    }

    private static Path resolveFrontendDirectory() {
        String configured = System.getenv("FRONTEND_DIR");
        if (configured != null && !configured.isBlank()) {
            Path explicit = Path.of(configured).toAbsolutePath().normalize();
            if (!Files.isDirectory(explicit)) {
                throw new IllegalStateException("FRONTEND_DIR is not a directory: " + explicit);
            }
            return explicit;
        }

        Path fromBackendDirectory = Path.of("../Frontend").toAbsolutePath().normalize();
        if (Files.isDirectory(fromBackendDirectory)) {
            return fromBackendDirectory;
        }
        Path fromRepositoryRoot = Path.of("Frontend").toAbsolutePath().normalize();
        if (Files.isDirectory(fromRepositoryRoot)) {
            return fromRepositoryRoot;
        }
        throw new IllegalStateException(
                "Frontend directory not found. Run from Backend/ or repository root, "
                        + "or set FRONTEND_DIR to the Frontend directory.");
    }

    private static int readPort() {
        String configuredPort = System.getenv("PORT");
        if (configuredPort == null || configuredPort.isBlank()) {
            return DEFAULT_PORT;
        }
        try {
            int port = Integer.parseInt(configuredPort);
            if (port < 1 || port > 65535) {
                throw new IllegalArgumentException("PORT must be between 1 and 65535");
            }
            return port;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("PORT must be a valid number", exception);
        }
    }
}
