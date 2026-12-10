package ru.miet.activitycontroller.core;

public enum ServerStatus {
    OK,
    WARNING,
    ERROR,
    CONTROL;

    public static ServerStatus DetermineServerStatus(PingResult ping) {
        if (ping == null || !ping.succeeded()) {return ERROR;}
        if (ping.responseTime() > AppSettings.getWarningThresholdSec()) {return WARNING;}
        return OK;
    }
}