package com.fooddonation.controllers;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Assumptions;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

class FrontendControllerTest {
    @TempDir
    Path temporaryDirectory;

    private HttpServer server;
    private ExecutorService executor;
    private HttpClient client;
    private URI baseUri;
    private boolean symlinkCreated;

    @BeforeEach
    void startServer() throws Exception {
        Path frontend = Files.createDirectory(temporaryDirectory.resolve("frontend"));
        Files.createDirectories(frontend.resolve("assets"));
        Files.writeString(frontend.resolve("index.html"), "<!doctype html><title>SharePlate</title>");
        Files.writeString(frontend.resolve("assets/app.js"), "console.log('frontend');");
        Files.writeString(frontend.resolve(".private"), "do not serve");

        Path outside = temporaryDirectory.resolve("outside.txt");
        Files.writeString(outside, "outside the frontend root");
        try {
            Files.createSymbolicLink(frontend.resolve("outside-link.txt"), outside);
            symlinkCreated = true;
        } catch (UnsupportedOperationException | SecurityException exception) {
            symlinkCreated = false;
        } catch (java.io.IOException exception) {
            symlinkCreated = false;
        }

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newSingleThreadExecutor();
        server.setExecutor(executor);
        server.createContext("/", new FrontendController(frontend));
        server.start();

        baseUri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Test
    void servesRootHtmlWithSecurityHeaders() throws Exception {
        HttpResponse<String> response = get("");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("SharePlate"));
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .startsWith("text/html"));
        assertEquals("nosniff", response.headers().firstValue("X-Content-Type-Options").orElse(""));
        assertTrue(response.headers().firstValue("Content-Security-Policy").orElse("")
                .contains("frame-ancestors 'none'"));
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElse(""));
    }

    @Test
    void servesAssetsWithTheirMimeTypes() throws Exception {
        HttpResponse<String> response = get("assets/app.js");

        assertEquals(200, response.statusCode());
        assertEquals("console.log('frontend');", response.body());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .startsWith("application/javascript"));
    }

    @Test
    void supportsHeadAndRejectsUnsupportedMethods() throws Exception {
        HttpResponse<String> head = client.send(
                HttpRequest.newBuilder(baseUri.resolve("index.html")).method("HEAD",
                        HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, head.statusCode());
        assertTrue(head.body().isEmpty());

        HttpResponse<String> post = client.send(
                HttpRequest.newBuilder(baseUri).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(405, post.statusCode());
        assertEquals("GET, HEAD", post.headers().firstValue("Allow").orElse(""));
    }

    @Test
    void doesNotServeHiddenOrParentDirectoryFiles() throws Exception {
        assertEquals(404, get(".private").statusCode());

        HttpResponse<String> traversal = get("%2e%2e/outside.txt");
        assertNotEquals(200, traversal.statusCode());
    }

    @Test
    void rejectsAssetsLargerThanTheConfiguredLimit() throws Exception {
        Path oversized = temporaryDirectory.resolve("frontend/oversized.bin");
        Files.write(oversized, new byte[5 * 1024 * 1024 + 1]);

        assertEquals(413, get("oversized.bin").statusCode());
    }

    @Test
    void doesNotFollowSymlinksOutsideTheFrontendRoot() throws Exception {
        Assumptions.assumeTrue(symlinkCreated, "Symbolic links are not available on this runtime");

        HttpResponse<String> response = get("outside-link.txt");

        assertEquals(404, response.statusCode());
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve(path)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
