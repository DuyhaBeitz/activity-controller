package ru.miet.activitycontroller.core;

/**
 * Result of a plain TCP connect check (address stored as tcp://host:port).
 * Both times are in seconds; on failure connectTime holds the timeout so that
 * averages are penalised, the same way as for HTTP.
 */
public record TcpPingResult(
        String host,
        String remoteIp,
        int remotePort,
        double dnsTime,
        double connectTime,
        ErrorType error
) implements PingResult {

    @Override
    public double totalTime() {
        return dnsTime + connectTime;
    }

    @Override
    public double responseTime() {
        return totalTime();
    }

    @Override
    public String target() {
        return "tcp://" + host + ":" + remotePort;
    }

    @Override
    public String toString() {
        return String.format(
                "host: %s%n" +
                        "remoteIp: %s%n" +
                        "remotePort: %d%n" +
                        "dnsTime: %.6f%n" +
                        "connectTime: %.6f%n" +
                        "totalTime: %.6f%n" +
                        "error: %s",
                host, remoteIp, remotePort, dnsTime, connectTime, totalTime(), error
        );
    }
}