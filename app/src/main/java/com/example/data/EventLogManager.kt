package com.example.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

object EventLogManager {
    private const val MAX_ENTRIES = 80
    private val counter = AtomicLong(1L)
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val _entries = MutableStateFlow<List<SystemLogEntry>>(emptyList())
    val entries: StateFlow<List<SystemLogEntry>> = _entries.asStateFlow()

    fun log(tag: String, message: String, severity: LogSeverity = LogSeverity.INFO) {
        val ts = synchronized(timeFormat) { timeFormat.format(Date()) }
        val item = SystemLogEntry(
            id = counter.getAndIncrement(),
            timestamp = ts,
            tag = tag,
            message = message,
            severity = severity
        )
        _entries.update { current ->
            (listOf(item) + current).take(MAX_ENTRIES)
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }
}
