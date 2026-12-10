package ru.miet.activitycontroller.core;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;

public class Pinger {

    /** Overall time limit for one ping, in seconds. */
    private static final int MAX_TIME_SECONDS = 10;

    private static final String TCP_SCHEME = "tcp://";

    /**
     * Checks a service. Addresses starting with {@code tcp://host:port} get a plain TCP
     * connect check; everything else is requested over HTTP(S) with curl.
     * Never throws: on any failure the result has a non-null error() and totalTime = max time.
     */
    public static PingResult runPing(String address) {
        if (address.startsWith(TCP_SCHEME)) {
            return runTcpPing(address.substring(TCP_SCHEME.length()));
        }
        return runHttpPing(address);
    }

    // ------------------------------------------------------------------ HTTP

    private static PingResult runHttpPing(String host) {
        try {

            String os = System.getProperty("os.name").toLowerCase();

            String crl = "curl";
            String devnul = "/dev/null";
            if (os.contains("win")) {
                crl = "curl.exe";
                devnul = "NUL";
            }

            Process process = new ProcessBuilder(
                    crl,
                    "-sS",
                    "-L",
                    "--max-time", String.valueOf(MAX_TIME_SECONDS),
                    "-o", devnul,
                    "-w",
                    "%{http_code}\t" +
                    "%{time_namelookup}\t" +
                    "%{time_connect}\t" +
                    "%{time_appconnect}\t" +
                    "%{time_pretransfer}\t" +
                    "%{time_redirect}\t" +
                    "%{time_starttransfer}\t" +
                    "%{time_total}\t" +
                    "%{size_download}\t" +
                    "%{speed_download}\t" +
                    "%{remote_ip}\t" +
                    "%{remote_port}\t" +
                    "%{url_effective}\n",
                    host
            ).start();

            String line;

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                line = reader.readLine();
            }

            int exitCode = process.waitFor();

            if (exitCode != 0 || line == null) {
                return httpFailed(host, errorFromCurlExit(exitCode));
            }

            String[] p = line.split("\t", -1);

            // error is null: HttpPingResult derives it from the HTTP code
            return new HttpPingResult(
                    Integer.parseInt(p[0]),
                    Double.parseDouble(p[1]),
                    Double.parseDouble(p[2]),
                    Double.parseDouble(p[3]),
                    Double.parseDouble(p[4]),
                    Double.parseDouble(p[5]),
                    Double.parseDouble(p[6]),
                    Double.parseDouble(p[7]),
                    Long.parseLong(p[8]),
                    Double.parseDouble(p[9]),
                    p[10],
                    Integer.parseInt(p[11]),
                    p[12],
                    null
            );

        } catch (Exception e) {
            return httpFailed(host, ErrorType.UNKNOWN);
        }
    }

    /** Maps curl's exit code to an error type (see "man curl", EXIT CODES). */
    private static ErrorType errorFromCurlExit(int exitCode) {
        return switch (exitCode) {
            case 6 -> ErrorType.DNS_FAILURE;                    // could not resolve host
            case 7 -> ErrorType.UNREACHABLE;                    // failed to connect
            case 28 -> ErrorType.TIMEOUT;                       // operation timed out
            case 35, 51, 58, 59, 60, 77, 83 -> ErrorType.TLS_FAILURE;
            case 47, 52, 56 -> ErrorType.BAD_RESPONSE;          // too many redirects, empty reply, recv failure
            default -> ErrorType.UNKNOWN;
        };
    }

    private static PingResult httpFailed(String host, ErrorType error) {
        return new HttpPingResult(0, 0, 0, 0, 0, 0, 0, MAX_TIME_SECONDS, 0, 0, "", 0, host, error);
    }

    // ------------------------------------------------------------------- TCP

    /** @param hostPort "host:port"; the port is required. */
    private static PingResult runTcpPing(String hostPort) {
        int colon = hostPort.lastIndexOf(':');
        if (colon <= 0 || colon == hostPort.length() - 1) {
            return tcpFailed(hostPort, 0, ErrorType.UNKNOWN);
        }

        String host = hostPort.substring(0, colon);
        int port;
        try {
            port = Integer.parseInt(hostPort.substring(colon + 1));
        } catch (NumberFormatException e) {
            return tcpFailed(host, 0, ErrorType.UNKNOWN);
        }

        try {
            long t0 = System.nanoTime();
            InetAddress address = InetAddress.getByName(host);
            long t1 = System.nanoTime();

            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(address, port), MAX_TIME_SECONDS * 1000);
            }
            long t2 = System.nanoTime();

            return new TcpPingResult(host, address.getHostAddress(), port,
                    (t1 - t0) / 1e9, (t2 - t1) / 1e9, null);

        } catch (UnknownHostException e) {
            return tcpFailed(host, port, ErrorType.DNS_FAILURE);
        } catch (SocketTimeoutException e) {
            return tcpFailed(host, port, ErrorType.TIMEOUT);
        } catch (SocketException e) {   // connection refused, no route to host, ...
            return tcpFailed(host, port, ErrorType.UNREACHABLE);
        } catch (Exception e) {
            return tcpFailed(host, port, ErrorType.UNKNOWN);
        }
    }

    private static PingResult tcpFailed(String host, int port, ErrorType error) {
        return new TcpPingResult(host, "", port, 0, MAX_TIME_SECONDS, error);
    }
}