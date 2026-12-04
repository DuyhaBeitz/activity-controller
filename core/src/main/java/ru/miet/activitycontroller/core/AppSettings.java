package ru.miet.activitycontroller.core;

import java.util.List;
import java.util.prefs.Preferences;

public class AppSettings
{
    private static final Preferences PREFS = Preferences.userNodeForPackage(AppSettings.class);

    private static final String KEY_DARK_THEME = "dark_theme";
    // private static final String KEY_POLLING_INTERVAL = "polling_interval_sec";
    private static final String KEY_WARNING_THRESHOLD = "warning_threshold_sec";
    private static final String KEY_CHART_RANGES = "chart_ranges";

    private static boolean darkTheme;
    // private static int pollingIntervalSec;
    private static double warningThresholdSec;
    private static List<ChartRange> chartRanges;

    // Загружаем сохранённые настройки при первом обращении к классу
    static
    {
        darkTheme = PREFS.getBoolean(KEY_DARK_THEME, false);
        // pollingIntervalSec = PREFS.getInt(KEY_POLLING_INTERVAL, 5);
        warningThresholdSec = PREFS.getDouble(KEY_WARNING_THRESHOLD, 3.0);
        String savedRanges = PREFS.get(KEY_CHART_RANGES, "MIN_15,HOUR_1,HOUR_24,DAYS_7");
        chartRanges = parseChartRanges(savedRanges);
    }

    public static boolean isDarkTheme()
    {
        return darkTheme;
    }

    public static void setDarkTheme(boolean dark)
    {
        darkTheme = dark;
        PREFS.putBoolean(KEY_DARK_THEME, dark);
    }

    // public static int getPollingIntervalSec()
    // {
    //     return pollingIntervalSec;
    // }

    // public static void setPollingIntervalSec(int seconds)
    // {
    //     pollingIntervalSec = seconds;
    //     PREFS.putInt(KEY_POLLING_INTERVAL, seconds);
    // }

     public static double getWarningThresholdSec()
     {
         return warningThresholdSec;
     }

     public static void setWarningThresholdSec(double seconds)
     {
         warningThresholdSec = seconds;
         PREFS.putDouble(KEY_WARNING_THRESHOLD, seconds);
     }

    public static List<ChartRange> getChartRanges()
    {
        return List.copyOf(chartRanges);
    }

    public static void setChartRanges(List<ChartRange> ranges)
    {
        if (ranges == null || ranges.size() != 4)
        {
            throw new IllegalArgumentException("Необходимо выбрать ровно 4 временных промежутка.");
        }
        List<ChartRange> sorted = ranges.stream()
                .sorted(java.util.Comparator.comparingLong(ChartRange::getMillis))
                .toList();

        chartRanges = sorted;
        String serialized = String.join(",", sorted.stream().map(Enum::name).toList());
        PREFS.put(KEY_CHART_RANGES, serialized);
    }

    private static List<ChartRange> parseChartRanges(String raw)
    {
        try
        {
            List<ChartRange> list = new java.util.ArrayList<>();
            for (String token : raw.split(","))
            {
                if (!token.isBlank())
                {
                    list.add(ChartRange.valueOf(token.trim()));
                }
            }
            if (list.size() == 4)
            {
                return list.stream()
                        .sorted(java.util.Comparator.comparingLong(ChartRange::getMillis))
                        .toList();
            }
        }
        catch (Exception ignored) {}

        return List.of(ChartRange.MIN_15, ChartRange.HOUR_1, ChartRange.HOUR_24, ChartRange.DAYS_7);
    }
}