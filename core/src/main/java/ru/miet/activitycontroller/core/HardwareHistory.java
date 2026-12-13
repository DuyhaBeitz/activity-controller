package ru.miet.activitycontroller.core;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Stores hardware history for every server with the hardware_analytics tag.
 * Every entry is one line of JSON (JSONL) in {@code data/<id>/hardware.jsonl}, oldest first.
 * Failed queries are stored too (success == false) so downtime is visible.
 * Averages/maxima only take successful entries into account; they return null if there are none.
 */
public class HardwareHistory {

    private static final String DATA_DIR = "data";
    private static final String HISTORY_FILE_NAME = "hardware.jsonl";

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public record HistoryEntry(LocalDateTime timestamp, HardwareQuery.HardwareResult hardware) {
    }

    private HardwareHistory() {
    }

    // Writing

    public static void AppendWrite(int id, HardwareQuery.HardwareResult result) throws IOException {
        AppendWrite(id, result, LocalDateTime.now());
    }

    public static void AppendWrite(int id, HardwareQuery.HardwareResult result, LocalDateTime timestamp) throws IOException {
        if (result == null) {
            return;
        }

        Path historyFile = HistoryFile(id);
        Files.createDirectories(historyFile.getParent());

        String line = MAPPER.writeValueAsString(new HistoryEntry(timestamp, result)) + "\n";
        Files.writeString(historyFile, line, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    // Reading

    public static List<HistoryEntry> GetLastN(int id, int count) throws IOException {
        List<HistoryEntry> all = ReadAll(id);
        int fromIndex = Math.max(0, all.size() - Math.max(0, count));
        return all.subList(fromIndex, all.size());
    }

    public static List<HistoryEntry> GetBetween(int id, LocalDateTime from, LocalDateTime to) throws IOException {
        List<HistoryEntry> result = new ArrayList<>();
        for (HistoryEntry entry : ReadAll(id)) {
            LocalDateTime ts = entry.timestamp();
            if (!ts.isBefore(from) && ts.isBefore(to)) {
                result.add(entry);
            }
        }
        return result;
    }

    public static List<HistoryEntry> GetSince(int id, Duration period) throws IOException {
        LocalDateTime now = LocalDateTime.now();
        return GetBetween(id, now.minus(period), now.plusNanos(1)); // +1ns so "now" itself is included
    }

    /**
     * Entries in [from, to) where the agent did not answer (success == false), oldest first.
     * CPU/memory values are not judged: there are no thresholds for them in the settings.
     */
    public static List<HistoryEntry> GetIncidentsBetween(int id, LocalDateTime from, LocalDateTime to) throws IOException {
        List<HistoryEntry> result = new ArrayList<>();
        for (HistoryEntry entry : GetBetween(id, from, to)) {
            if (!entry.hardware().success()) {
                result.add(entry);
            }
        }
        return result;
    }

    /** Most recent entry (successful or not), or null if there is no history. */
    public static HistoryEntry GetLatest(int id) throws IOException {
        List<HistoryEntry> last = GetLastN(id, 1);
        return last.isEmpty() ? null : last.get(0);
    }

    // Statistics (all take a list of entries so the UI can pass any period/count it already loaded)

    /** Share of successful queries in percent (0..100). Null if the list is empty. */
    public static Double Availability(List<HistoryEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return null;
        }
        int ok = 0;
        for (HistoryEntry e : entries) {
            if (e.hardware().success()) {
                ok++;
            }
        }
        return ok * 100.0 / entries.size();
    }

    public static Double Availability(int id, Duration period) throws IOException {
        return Availability(GetSince(id, period));
    }

    public static Double Availability(int id, int count) throws IOException {
        return Availability(GetLastN(id, count));
    }

    public static Double AverageCpuPercent(List<HistoryEntry> entries) {
        return Average(entries, e -> e.hardware().cpu().usagePercent());
    }

    public static Double MaxCpuPercent(List<HistoryEntry> entries) {
        return Max(entries, e -> e.hardware().cpu().usagePercent());
    }

    public static Double AverageMemoryPercent(List<HistoryEntry> entries) {
        return Average(entries, e -> e.hardware().memory().usedPercent());
    }

    public static Double MaxMemoryPercent(List<HistoryEntry> entries) {
        return Max(entries, e -> e.hardware().memory().usedPercent());
    }

    public static Double AverageRxBytesPerSec(List<HistoryEntry> entries) {
        return Average(entries, e -> e.hardware().network().rxBytesPerSec());
    }

    public static Double AverageTxBytesPerSec(List<HistoryEntry> entries) {
        return Average(entries, e -> e.hardware().network().txBytesPerSec());
    }

    /** Average CPU temperature over entries that actually report one (value >= 0). Null if none do. */
    public static Double AverageCpuTemperature(List<HistoryEntry> entries) {
        if (entries == null) {
            return null;
        }
        double sum = 0.0;
        int n = 0;
        for (HistoryEntry e : entries) {
            if (e.hardware().success() && e.hardware().cpu().temperatureC() >= 0) {
                sum += e.hardware().cpu().temperatureC();
                n++;
            }
        }
        return n == 0 ? null : sum / n;
    }

    // Convenience overloads for "last N entries"

    public static Double AverageCpuPercent(int id, int count) throws IOException {
        return AverageCpuPercent(GetLastN(id, count));
    }

    public static Double AverageMemoryPercent(int id, int count) throws IOException {
        return AverageMemoryPercent(GetLastN(id, count));
    }

    // Internals

    private static Double Average(List<HistoryEntry> entries, ToDoubleFunction<HistoryEntry> value) {
        if (entries == null) {
            return null;
        }
        double sum = 0.0;
        int n = 0;
        for (HistoryEntry e : entries) {
            if (e.hardware().success()) {
                sum += value.applyAsDouble(e);
                n++;
            }
        }
        return n == 0 ? null : sum / n;
    }

    private static Double Max(List<HistoryEntry> entries, ToDoubleFunction<HistoryEntry> value) {
        if (entries == null) {
            return null;
        }
        Double max = null;
        for (HistoryEntry e : entries) {
            if (e.hardware().success()) {
                double v = value.applyAsDouble(e);
                if (max == null || v > max) {
                    max = v;
                }
            }
        }
        return max;
    }

    private static Path HistoryFile(int id) {
        return Paths.get(DATA_DIR, String.valueOf(id), HISTORY_FILE_NAME);
    }

    private static List<HistoryEntry> ReadAll(int id) throws IOException {
        Path historyFile = HistoryFile(id);
        List<HistoryEntry> entries = new ArrayList<>();

        if (!Files.isRegularFile(historyFile)) {
            return entries;
        }

        for (String line : Files.readAllLines(historyFile, StandardCharsets.UTF_8)) {
            if (!line.isBlank()) {
                entries.add(MAPPER.readValue(line, HistoryEntry.class));
            }
        }
        return entries;
    }
}