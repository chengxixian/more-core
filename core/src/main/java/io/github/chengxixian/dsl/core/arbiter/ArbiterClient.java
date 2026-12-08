package io.github.chengxixian.dsl.core.arbiter;

import io.github.chengxixian.dsl.core.config.DslConfig.WorkerEndpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight HTTP client for the Arbiter service described in Chapter 6 of the thesis.
 * Workers register their ID and host to obtain an assigned port; the Proxy polls until
 * all {@code worker_size} workers are registered.
 */
public final class ArbiterClient {
    private static final Logger LOGGER = LoggerFactory.getLogger(ArbiterClient.class);
    private static final Pattern PORT_PATTERN = Pattern.compile("\"port\"\\s*:\\s*(\\d+)");
    private static final Pattern ENTRY_PATTERN = Pattern.compile(
            "\\{[^}]*\"worker_id\"\\s*:\\s*(\\d+)[^}]*\"host\"\\s*:\\s*\"([^\"]+)\"[^}]*\"port\"\\s*:\\s*(\\d+)[^}]*}");

    private final String baseUrl;
    private final HttpClient http;

    public ArbiterClient(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public int registerWorker(int workerId, String host, int preferredPort) {
        String body = String.format(
                "{\"worker_id\":%d,\"host\":\"%s\",\"preferred_port\":%d}",
                workerId, escapeJson(host), preferredPort
        );
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/register"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new IllegalStateException("Arbiter /register returned HTTP " + resp.statusCode() + ": " + resp.body());
            }
            Matcher m = PORT_PATTERN.matcher(resp.body());
            if (!m.find()) {
                throw new IllegalStateException("Arbiter /register response missing port: " + resp.body());
            }
            int assignedPort = Integer.parseInt(m.group(1));
            LOGGER.info("Registered worker {} at {}:{} via arbiter {}", workerId, host, assignedPort, baseUrl);
            return assignedPort;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while registering with arbiter", e);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to reach arbiter at " + baseUrl, e);
        }
    }

    public List<WorkerEndpoint> awaitAllWorkers(int expectedWorkers, Duration timeout) {
        long deadlineNanos = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadlineNanos) {
            List<WorkerEndpoint> found = fetchWorkers(expectedWorkers);
            if (found.size() >= expectedWorkers) {
                LOGGER.info("Discovered {} workers via arbiter {}", found.size(), baseUrl);
                return found;
            }
            try {
                Thread.sleep(500L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for workers from arbiter", e);
            }
        }
        throw new IllegalStateException("Timed out waiting for " + expectedWorkers + " workers from arbiter " + baseUrl);
    }

    public List<WorkerEndpoint> fetchWorkers(int expectedWorkers) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/workers?expected=" + expectedWorkers))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        try {
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                return List.of();
            }
            List<WorkerEndpoint> endpoints = new ArrayList<>();
            Matcher m = ENTRY_PATTERN.matcher(resp.body());
            while (m.find()) {
                int id = Integer.parseInt(m.group(1));
                String host = m.group(2);
                int port = Integer.parseInt(m.group(3));
                endpoints.add(new WorkerEndpoint(id, host, port));
            }
            return endpoints;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        } catch (IOException e) {
            LOGGER.debug("Arbiter poll failed ({}): {}", baseUrl, e.getMessage());
            return List.of();
        }
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
