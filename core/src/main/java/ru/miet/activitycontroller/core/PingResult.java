package ru.miet.activitycontroller.core;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Result of one availability check. Everything that does not depend on the
 * protocol (success, error type, timings, remote endpoint) is available here;
 * protocol-specific details live only in the concrete type, e.g.
 * {@code if (ping instanceof HttpPingResult http) { http.httpCode(); }}.
 *
 * In JSON history the concrete type is stored in the "type" property.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type", defaultImpl = HttpPingResult.class)
@JsonSubTypes({
        @JsonSubTypes.Type(value = HttpPingResult.class, name = "http"),
        @JsonSubTypes.Type(value = TcpPingResult.class, name = "tcp")
})
public sealed interface PingResult permits HttpPingResult, TcpPingResult {

    /** Why the check failed, or null if it succeeded. */
    ErrorType error();

    /** Time of the whole check in seconds. On failure it is the timeout, so averages are penalised. */
    double totalTime();

    /** Seconds until the service first answered (HTTP: time to first byte, TCP: connect time). */
    double responseTime();

    String remoteIp();

    int remotePort();

    /** What was checked, in the form it is stored in the database (URL or tcp://host:port). */
    String target();

    default boolean succeeded() {
        return error() == null;
    }
}