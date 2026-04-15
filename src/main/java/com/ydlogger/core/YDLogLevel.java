package com.ydlogger.core;

public enum YDLogLevel {
    NONE(0),
    ERROR(1),
    INFO(2),
    DETAIL(3),
    DEBUG(4),
    VERBOSE(5);

    private final int value;

    YDLogLevel(int value) {
        this.value = value;
    }

    public int getValue() {
        return value;
    }
}
