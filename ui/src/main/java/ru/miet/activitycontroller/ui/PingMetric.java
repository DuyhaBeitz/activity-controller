package ru.miet.activitycontroller.ui;

import ru.miet.activitycontroller.core.HardwareQuery.HardwareResult;
import ru.miet.activitycontroller.core.HttpPingResult;
import ru.miet.activitycontroller.core.PingResult;
import ru.miet.activitycontroller.core.TcpPingResult;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

public enum PingMetric
{
    // Сетевые метрики (PingHistory)
    TOTAL_TIME("Общее время ответа (с)", "с", true, false, PingResult::totalTime, null),

    TTFB("Время до первого байта / TTFB (с)", "с", false, false,
            p -> (p instanceof HttpPingResult http) ? http.ttfb() : 0.0, null),

    DNS_TIME("DNS-запрос (с)", "с", true, false, p -> {
        if (p instanceof HttpPingResult http) return http.dnsTime();
        if (p instanceof TcpPingResult tcp) return tcp.dnsTime();
        return 0.0;
    }, null),

    TCP_TIME("TCP-подключение (с)", "с", true, false, p -> {
        if (p instanceof HttpPingResult http) return http.tcpConnectTime();
        if (p instanceof TcpPingResult tcp) return tcp.connectTime();
        return 0.0;
    }, null),

    TLS_TIME("TLS-рукопожатие (с)", "с", false, false,
            p -> (p instanceof HttpPingResult http) ? http.tlsTime() : 0.0, null),

    DOWNLOAD_SPEED("Скорость загрузки (КБ/с)", "КБ/с", false, false,
            p -> (p instanceof HttpPingResult http) ? http.downloadSpeed() / 1024.0 : 0.0, null),

    HTTP_CODE("HTTP-код ответа", "", false, false,
            p -> (p instanceof HttpPingResult http) ? (double) http.httpCode() : 0.0, null),

    // Аппаратные метрики (HardwareHistory)
    HW_CPU_USAGE("CPU: Загрузка (%)", "%", true, true, null, r -> r.cpu().usagePercent()),
    HW_RAM_USAGE("RAM: Использование (%)", "%", true, true, null, r -> r.memory().usedPercent()),
    HW_RX_SPEED("Сеть: Входящий трафик RX (КБ/с)", "КБ/с", true, true, null, r -> r.network().rxBytesPerSec() / 1024.0),
    HW_TX_SPEED("Сеть: Исходящий трафик TX (КБ/с)", "КБ/с", true, true, null, r -> r.network().txBytesPerSec() / 1024.0);

    private final String title;
    private final String unit;
    private final boolean tcpSupported;
    private final boolean hardwareMetric;
    private final ToDoubleFunction<PingResult> pingExtractor;
    private final ToDoubleFunction<HardwareResult> hwExtractor;

    PingMetric(String title, String unit, boolean tcpSupported, boolean hardwareMetric,
               ToDoubleFunction<PingResult> pingExtractor,
               ToDoubleFunction<HardwareResult> hwExtractor)
    {
        this.title = title;
        this.unit = unit;
        this.tcpSupported = tcpSupported;
        this.hardwareMetric = hardwareMetric;
        this.pingExtractor = pingExtractor;
        this.hwExtractor = hwExtractor;
    }

    public boolean isHardware()
    {
        return hardwareMetric;
    }

    public double extract(PingResult ping)
    {
        return pingExtractor != null ? pingExtractor.applyAsDouble(ping) : 0.0;
    }

    public double extractHardware(HardwareResult hw)
    {
        return hwExtractor != null ? hwExtractor.applyAsDouble(hw) : 0.0;
    }

    public String getUnit()
    {
        return unit;
    }

    public static List<PingMetric> forServer(String address, boolean hasHardwareTag)
    {
        boolean isTcp = address != null && address.trim().toLowerCase().startsWith("tcp://");
        List<PingMetric> list = new ArrayList<>();

        for (PingMetric m : values())
        {
            if (m.hardwareMetric)
            {
                if (hasHardwareTag) list.add(m);
            }
            else if (!isTcp || m.tcpSupported)
            {
                list.add(m);
            }
        }
        return list;
    }

    @Override
    public String toString()
    {
        return title;
    }
}
