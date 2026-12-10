package ru.miet.activitycontroller.core;

/**
 * Result of an HTTP(S) check done with curl. All timings are in seconds and
 * cumulative from the start, as reported by curl.
 *
 * {@code error} may be passed as null: it is then derived from the HTTP code
 * (2xx/3xx = success). This also makes history lines written before the field
 * existed read correctly.
 */
public record HttpPingResult(
        int httpCode,
        double dnsTime,
        double tcpConnectTime,
        double tlsTime,
        double preTransferTime,
        double redirectTime,
        double ttfb,
        double totalTime,
        long size,
        double downloadSpeed,
        String remoteIp,
        int remotePort,
        String effectiveUrl,
        ErrorType error
) implements PingResult {

    public HttpPingResult {
        if (error == null && (httpCode < 200 || httpCode >= 400)) {
            error = httpCode == 0 ? ErrorType.UNKNOWN : ErrorType.BAD_RESPONSE;
        }
    }

    @Override
    public double responseTime() {
        return ttfb;
    }

    @Override
    public String target() {
        return effectiveUrl;
    }

    @Override
    public String toString() {
        return String.format(
                "httpCode: %d%n" +
                "dnsTime: %.6f%n" +
                "tcpConnectTime: %.6f%n" +
                "tlsTime: %.6f%n" +
                "preTransferTime: %.6f%n" +
                "redirectTime: %.6f%n" +
                "ttfb: %.6f%n" +
                "totalTime: %.6f%n" +
                "size: %d%n" +
                "downloadSpeed: %.2f%n" +
                "remoteIp: %s%n" +
                "remotePort: %d%n" +
                "effectiveUrl: %s%n" +
                "error: %s",
                httpCode, dnsTime, tcpConnectTime, tlsTime, preTransferTime, redirectTime,
                ttfb, totalTime, size, downloadSpeed, remoteIp, remotePort, effectiveUrl, error
        );
    }
}