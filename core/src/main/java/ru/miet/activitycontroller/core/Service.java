package ru.miet.activitycontroller.core;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Service {

    private static final ExecutorService PING_EXECUTOR =
            Executors.newVirtualThreadPerTaskExecutor();

    // IDs of servers that are down and already reported
    private static final Set<Object> REPORTED_DOWN = ConcurrentHashMap.newKeySet();

    public static CompletableFuture<Void> update(Database database)
            throws SQLException {

        if (database == null) {
            return CompletableFuture.completedFuture(null);
        }

        List<Database.ServerResult> servers = database.getServers();
        List<CompletableFuture<Void>> futures = new ArrayList<>();

        for (Database.ServerResult server : servers) {
            futures.add(pingTask(database, server, database.hasTag(server.id(), SystemTag.FAILURE_REPORT)));

            // Tag is checked on the calling thread so the SQLite connection
            // is not read from several threads at once.
            if (database.hasTag(server.id(), SystemTag.HARDWARE_ANALYTICS)) {
                futures.add(hardwareTask(server));
            }
        }

        return CompletableFuture.allOf(
                futures.toArray(new CompletableFuture[0])
        );
    }

    private static CompletableFuture<Void> pingTask(Database database, Database.ServerResult server, boolean report_failure) {
        return CompletableFuture
                .supplyAsync(() -> Pinger.runPing(server.address()), PING_EXECUTOR)
                .thenAcceptAsync(ping -> {
                    ServerStatus newStatus = ServerStatus.DetermineServerStatus(ping);
                    if (report_failure) {
                        if (ping.succeeded()) {
                            REPORTED_DOWN.remove(server.id());
                        } else if (REPORTED_DOWN.add(server.id())) {
                            var client = new EmailClient(EmailClient.EmailConfig.fromSettings());
                            var result = client.sendReport(AppSettings.getEmailRecipients(), "Server report", ping.toString());
                            if (!result.success()) {
                                System.out.println(result.error());
                                REPORTED_DOWN.remove(server.id()); // try again next time
                            }
                        }
                    }
                    try {
                        PingHistory.AppendWrite(server.id(), ping);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                    if (server.status() == ServerStatus.CONTROL
                            && newStatus != ServerStatus.OK) {
                        return;
                    }

                    if (newStatus != server.status()) {
                        try {
                            database.updateServerStatus(server.id(), newStatus);
                        } catch (SQLException e) {
                            throw new RuntimeException(e);
                        }
                    }
                }, PING_EXECUTOR);
    }

    private static CompletableFuture<Void> hardwareTask(Database.ServerResult server) {
        return CompletableFuture
                .supplyAsync(() -> HardwareQuery.runQuery(server.address()), PING_EXECUTOR)
                .thenAcceptAsync(result -> {
                    try {
                        HardwareHistory.AppendWrite(server.id(), result);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
    }
}