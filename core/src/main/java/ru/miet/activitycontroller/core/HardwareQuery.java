package ru.miet.activitycontroller.core;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Queries the hardware agent running on a monitored server.
 */
public class HardwareQuery {

    /** Port the agent listens on. */
    private static final int AGENT_PORT = 8081;
    private static final String AGENT_PATH = "/metrics";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    /** Fields are -1 when the agent cannot provide them (e.g. temperature in a VM). */
    public record CpuStats(double usagePercent, int cores, double loadAverage1m, double temperatureC) {
    }

    public record MemoryStats(long totalBytes, long usedBytes, long swapTotalBytes, long swapUsedBytes) {
        public double usedPercent() {
            return totalBytes > 0 ? usedBytes * 100.0 / totalBytes : 0.0;
        }
    }

    public record NetworkStats(double rxBytesPerSec, double txBytesPerSec, long rxBytesTotal, long txBytesTotal) {
    }

    /** The payload the agent sends. */
    public record HardwareStats(CpuStats cpu, MemoryStats memory, NetworkStats network) {
    }

    /**
     * Result of one query. Check {@link #success()} first; when it is false,
     * cpu/memory/network are zero-filled and {@code error} says what went wrong.
     */
    public record HardwareResult(
            boolean success,
            String error,
            double responseTime,
            CpuStats cpu,
            MemoryStats memory,
            NetworkStats network
    ) {
    }

    private HardwareQuery() {
    }

    /**
     * @param address the server address as stored in the database (with or without scheme);
     *                only the host is used, the agent port is fixed.
     */
    public static HardwareResult runQuery(String address) {
        long start = System.nanoTime();
        try {
            HttpRequest request = HttpRequest.newBuilder(buildUri(address))
                    .timeout(REQUEST_TIMEOUT)
                    .GET()
                    .build();

            HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            double elapsed = (System.nanoTime() - start) / 1e9;

            if (response.statusCode() != 200) {
                return failed("HTTP " + response.statusCode(), elapsed);
            }

            HardwareStats stats = MAPPER.readValue(response.body(), HardwareStats.class);
            if (stats == null || stats.cpu() == null || stats.memory() == null || stats.network() == null) {
                return failed("Incomplete agent response", elapsed);
            }

            return new HardwareResult(true, "", elapsed, stats.cpu(), stats.memory(), stats.network());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return failed("Interrupted", (System.nanoTime() - start) / 1e9);
        } catch (Exception e) {
            return failed(String.valueOf(e.getMessage()), (System.nanoTime() - start) / 1e9);
        }
    }

    private static URI buildUri(String address) {
        String withScheme = address.contains("://") ? address : "http://" + address;
        String host = URI.create(withScheme).getHost();
        return URI.create("http://" + host + ":" + AGENT_PORT + AGENT_PATH);
    }

    private static HardwareResult failed(String error, double elapsed) {
        return new HardwareResult(
                false,
                error,
                elapsed,
                new CpuStats(0, 0, -1, -1),
                new MemoryStats(0, 0, 0, 0),
                new NetworkStats(0, 0, 0, 0)
        );
    }
}