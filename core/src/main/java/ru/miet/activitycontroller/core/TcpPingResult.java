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
}