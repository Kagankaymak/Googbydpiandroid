package com.goodbyedpi.turkey.vpn

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

object VpnState {
    @Volatile
    var state: ConnectionState = ConnectionState.DISCONNECTED
        private set

    @Volatile
    var activePresetName: String = ""
        private set

    @Volatile
    var activeDns: String = ""
        private set

    private val logs = ArrayDeque<String>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun updateState(newState: ConnectionState, presetName: String = activePresetName, dns: String = activeDns) {
        activePresetName = presetName
        activeDns = dns
        state = newState
        notifyListeners()
    }

    fun log(message: String) {
        synchronized(logs) {
            logs.addLast("[${timeFormat.format(Date())}] $message")
            if (logs.size > 60) logs.removeFirst()
        }
        notifyListeners()
    }

    fun getLogsText(): String = synchronized(logs) { logs.joinToString("\n") }

    private fun notifyListeners() {
        for (listener in listeners) {
            listener()
        }
    }
}
