package io.github.jack4b.shield.data.adblock

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger

enum class VpnStatus { OFF, STARTING, ON, ERROR }

data class VpnState(
    val status: VpnStatus = VpnStatus.OFF,
    val startedAt: Long = 0,
    val blocked: Int = 0,
    val total: Int = 0,
    val blockedDomains: Int = 0,
    val error: String? = null,
    /** Prywatny DNS (DoT) z nazwą serwera — omija filtr. */
    val privateDnsBypass: Boolean = false,
)

data class QueryLogEntry(val time: Long, val name: String, val blocked: Boolean, val reason: String, val app: String?)

/** Stan działającego VPN dla ekranów (usługa ↔ UI w jednym procesie). */
class AdblockRuntime {
    private val _state = MutableStateFlow(VpnState())
    val state: StateFlow<VpnState> = _state.asStateFlow()

    private val _log = MutableStateFlow<List<QueryLogEntry>>(emptyList())
    val log: StateFlow<List<QueryLogEntry>> = _log.asStateFlow()

    private val _stopRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val stopRequests: SharedFlow<Unit> = _stopRequests.asSharedFlow()

    val blocked = AtomicInteger()
    val total = AtomicInteger()

    fun update(transform: (VpnState) -> VpnState) { _state.value = transform(_state.value) }

    fun publishCounters() = update { it.copy(blocked = blocked.get(), total = total.get()) }

    @Synchronized
    fun record(entry: QueryLogEntry) {
        val cur = _log.value
        _log.value = (listOf(entry) + cur).take(MAX_LOG)
    }

    fun clearLog() { _log.value = emptyList() }

    fun requestStop() { _stopRequests.tryEmit(Unit) }

    fun reset() {
        blocked.set(0); total.set(0)
    }

    companion object {
        const val MAX_LOG = 300
    }
}
