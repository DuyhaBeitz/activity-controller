package ru.miet.activitycontroller.core;

/**
 * Tags created and used by the app itself. Code refers to them by {@link #key()},
 * which never changes; {@link #displayName()} is only the label shown to users.
 * They are inserted into the database on startup (see Database).
 */
public enum SystemTag {
    SHOW_ON_MAP("show_on_map", "Shown on map"),
    HARDWARE_ANALYTICS("hardware_analytics", "Hardware analytics"),
    FAILURE_REPORT("failure_report", "Failure report");

    private final String key;
    private final String displayName;

    SystemTag(String key, String displayName) {
        this.key = key;
        this.displayName = displayName;
    }

    public String key() {
        return key;
    }

    public String displayName() {
        return displayName;
    }
}