package ru.miet.activitycontroller.ui;

import ru.miet.activitycontroller.core.PingResult;
import ru.miet.activitycontroller.core.Pinger;
import java.util.function.ToDoubleFunction;

// Enum, содержащий все метрики для графика
public enum PingMetric
{
    TOTAL_TIME("Общее время ответа (с)", "с", p -> p.totalTime()),
    TTFB("Время до первого байта / TTFB (с)", "с", p -> p.responseTime()),
    DNS_TIME("DNS-запрос (с)", "с", p -> p.responseTime()),
    TCP_TIME("TCP-подключение (с)", "с", p -> p.responseTime()),
    TLS_TIME("TLS-рукопожатие (с)", "с", p -> p.responseTime()),
    DOWNLOAD_SPEED("Скорость загрузки (КБ/с)", "КБ/с", p -> p.responseTime() / 1024.0),
    HTTP_CODE("HTTP-код ответа", "", p -> (double) p.responseTime());

    // Общие поля
    private final String title;
    private final String unit;
    private final ToDoubleFunction<PingResult> extractor;

    PingMetric(String title, String unit, ToDoubleFunction<PingResult> extractor)
    {
        this.title = title;
        this.unit = unit;
        this.extractor = extractor;
    }

    // Возвращает численное значение результата пинга по текущей метрике
    public double extract(PingResult ping)
    {
        return extractor.applyAsDouble(ping);
    }

    // Геттер единицы измерения
    public String getUnit()
    {
        return unit;
    }

    // Геттер названия метрики
    @Override
    public String toString()
    {
        return title;
    }
}
