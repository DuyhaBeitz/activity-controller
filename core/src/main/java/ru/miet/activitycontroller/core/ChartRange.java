package ru.miet.activitycontroller.core;

import java.util.concurrent.TimeUnit;

public enum ChartRange
{
    MIN_1("1 мин", TimeUnit.MINUTES.toMillis(1)),
    MIN_5("5 мин", TimeUnit.MINUTES.toMillis(5)),
    MIN_15("15 мин", TimeUnit.MINUTES.toMillis(15)),
    MIN_30("30 мин", TimeUnit.MINUTES.toMillis(30)),
    HOUR_1("1 час", TimeUnit.HOURS.toMillis(1)),
    HOUR_6("6 часов", TimeUnit.HOURS.toMillis(6)),
    HOUR_24("24 часа", TimeUnit.HOURS.toMillis(24)),
    DAYS_7("7 дней", TimeUnit.DAYS.toMillis(7));

    private final String label;
    private final long millis;

    ChartRange(String label, long millis)
    {
        this.label = label;
        this.millis = millis;
    }

    public String getLabel()
    {
        return label;
    }

    public long getMillis()
    {
        return millis;
    }
}
