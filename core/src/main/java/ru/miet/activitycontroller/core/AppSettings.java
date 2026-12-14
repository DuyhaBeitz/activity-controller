package ru.miet.activitycontroller.core;

import java.util.List;
import java.util.prefs.Preferences;

public class AppSettings
{
    private static final Preferences PREFS = Preferences.userNodeForPackage(AppSettings.class);

    private static final String KEY_DARK_THEME = "dark_theme";
    private static final String KEY_POLLING_INTERVAL = "polling_interval_sec";
    private static final String KEY_WARNING_THRESHOLD = "warning_threshold_sec";
    private static final String KEY_CHART_RANGES = "chart_ranges";

    private static final String KEY_EMAIL_HOST = "email_host";
    private static final String KEY_EMAIL_PORT = "email_port";
    private static final String KEY_EMAIL_SECURITY = "email_security";
    private static final String KEY_EMAIL_USERNAME = "email_username";
    private static final String KEY_EMAIL_PASSWORD = "email_password";
    private static final String KEY_EMAIL_FROM = "email_from";
    private static final String KEY_EMAIL_RECIPIENTS = "email_recipients";

    private static boolean darkTheme;
    private static int pollingIntervalSec;
    private static double warningThresholdSec;
    private static List<ChartRange> chartRanges;

    private static String emailHost;
    private static int emailPort;
    private static EmailClient.Security emailSecurity;
    private static String emailUsername;
    private static String emailPassword;
    private static String emailFrom;
    private static List<String> emailRecipients;

    // Загружаем сохранённые настройки при первом обращении к классу
    static
    {
        darkTheme = PREFS.getBoolean(KEY_DARK_THEME, false);
        pollingIntervalSec = PREFS.getInt(KEY_POLLING_INTERVAL, 5);
        warningThresholdSec = PREFS.getDouble(KEY_WARNING_THRESHOLD, 3.0);
        String savedRanges = PREFS.get(KEY_CHART_RANGES, "MIN_15,HOUR_1,HOUR_24,DAYS_7");
        chartRanges = parseChartRanges(savedRanges);

        emailHost = PREFS.get(KEY_EMAIL_HOST, "");
        emailPort = PREFS.getInt(KEY_EMAIL_PORT, 587);
        emailSecurity = parseEmailSecurity(PREFS.get(KEY_EMAIL_SECURITY, EmailClient.Security.STARTTLS.name()));
        emailUsername = PREFS.get(KEY_EMAIL_USERNAME, "");
        emailPassword = PREFS.get(KEY_EMAIL_PASSWORD, "");
        emailFrom = PREFS.get(KEY_EMAIL_FROM, "");
        emailRecipients = parseEmailRecipients(PREFS.get(KEY_EMAIL_RECIPIENTS, ""));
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

    public static int getPollingIntervalSec()
    {
        return pollingIntervalSec;
    }

    public static void setPollingIntervalSec(int seconds)
    {
        pollingIntervalSec = seconds;
        PREFS.putInt(KEY_POLLING_INTERVAL, seconds);
    }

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

    // ---- Email (SMTP) ----
    // The password is stored by Preferences as plain text in the user profile (not encrypted).

    public static String getEmailHost()
    {
        return emailHost;
    }

    public static void setEmailHost(String host)
    {
        emailHost = host == null ? "" : host.strip();
        PREFS.put(KEY_EMAIL_HOST, emailHost);
    }

    public static int getEmailPort()
    {
        return emailPort;
    }

    public static void setEmailPort(int port)
    {
        if (port < 1 || port > 65535)
        {
            throw new IllegalArgumentException("Порт должен быть от 1 до 65535.");
        }
        emailPort = port;
        PREFS.putInt(KEY_EMAIL_PORT, port);
    }

    public static EmailClient.Security getEmailSecurity()
    {
        return emailSecurity;
    }

    public static void setEmailSecurity(EmailClient.Security security)
    {
        if (security == null)
        {
            throw new IllegalArgumentException("Необходимо выбрать тип шифрования.");
        }
        emailSecurity = security;
        PREFS.put(KEY_EMAIL_SECURITY, security.name());
    }

    public static String getEmailUsername()
    {
        return emailUsername;
    }

    public static void setEmailUsername(String username)
    {
        emailUsername = username == null ? "" : username.strip();
        PREFS.put(KEY_EMAIL_USERNAME, emailUsername);
    }

    public static String getEmailPassword()
    {
        return emailPassword;
    }

    public static void setEmailPassword(String password)
    {
        emailPassword = password == null ? "" : password;
        PREFS.put(KEY_EMAIL_PASSWORD, emailPassword);
    }

    public static String getEmailFrom()
    {
        return emailFrom;
    }

    public static void setEmailFrom(String from)
    {
        emailFrom = from == null ? "" : from.strip();
        PREFS.put(KEY_EMAIL_FROM, emailFrom);
    }

    public static List<String> getEmailRecipients()
    {
        return emailRecipients;
    }

    public static void setEmailRecipients(List<String> recipients)
    {
        emailRecipients = recipients == null
                ? List.of()
                : parseEmailRecipients(String.join(",", recipients));
        PREFS.put(KEY_EMAIL_RECIPIENTS, String.join(",", emailRecipients));
    }

    private static List<String> parseEmailRecipients(String raw)
    {
        return java.util.Arrays.stream(raw.split("[,;]"))
                .map(String::strip)
                .filter(address -> !address.isEmpty())
                .distinct()
                .toList();
    }

    private static EmailClient.Security parseEmailSecurity(String raw)
    {
        try
        {
            return EmailClient.Security.valueOf(raw.trim());
        }
        catch (Exception ignored)
        {
            return EmailClient.Security.STARTTLS;
        }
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