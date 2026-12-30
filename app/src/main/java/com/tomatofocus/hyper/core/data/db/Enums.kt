package com.tomatofocus.hyper.core.data.db

enum class SessionMode {
    COUNTDOWN,
    STOPWATCH,
    BREAK_SHORT,
    BREAK_LONG,
}

enum class SessionStatus {
    RUNNING,
    PAUSED,
    COMPLETED,
    ABORTED,
    ABORTED_EMERGENCY,
    INTERRUPTED,
}

enum class UsageSource {
    A11Y,
    USAGE_STATS,
}

fun SessionMode.isFocus(): Boolean = this == SessionMode.COUNTDOWN || this == SessionMode.STOPWATCH
fun SessionMode.isBreak(): Boolean = this == SessionMode.BREAK_SHORT || this == SessionMode.BREAK_LONG
