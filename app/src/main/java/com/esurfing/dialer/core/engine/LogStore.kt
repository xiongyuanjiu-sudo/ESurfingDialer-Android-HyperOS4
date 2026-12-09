package com.esurfing.dialer.core.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicLong

enum class LogLevel(val label: String) {
    DEBUG("DEBUG"),
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR"),
}

data class LogEntry(
    val id: Long,
    val time: String,
    val level: LogLevel,
    val message: String,
)

class LogStore(private val maxEntries: Int = 500) {
    private val seq = AtomicLong(0L)
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm:ss")

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    @Volatile
    var minLevel: LogLevel = LogLevel.INFO

    fun debug(msg: String) = append(LogLevel.DEBUG, msg)
    fun info(msg: String) = append(LogLevel.INFO, msg)
    fun warn(msg: String) = append(LogLevel.WARN, msg)
    fun error(msg: String) = append(LogLevel.ERROR, msg)

    fun clear() {
        _entries.value = emptyList()
    }

    fun exportText(): String = _entries.value.joinToString("\n") { entry ->
        "[${entry.time}] [${entry.level.label}] ${entry.message}"
    }

    private fun append(level: LogLevel, message: String) {
        if (level.ordinal < minLevel.ordinal) return
        val entry = LogEntry(
            id = seq.incrementAndGet(),
            time = timeFmt.format(LocalTime.now()),
            level = level,
            message = message,
        )
        _entries.update { current ->
            if (current.size >= maxEntries) {
                current.drop(current.size - maxEntries + 1) + entry
            } else {
                current + entry
            }
        }
    }
}
