package io.github.jack4b.shield.feature.rules

import io.github.jack4b.shield.R
import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jack4b.shield.ShieldApp
import io.github.jack4b.shield.data.calls.CallShieldRepository
import io.github.jack4b.shield.data.messages.MessageRule
import io.github.jack4b.shield.data.messages.MessageRuleType
import io.github.jack4b.shield.data.messages.MessageShieldRepository
import io.github.jack4b.shield.engine.call.CallRule
import io.github.jack4b.shield.engine.call.PhoneNumbers
import io.github.jack4b.shield.engine.call.RuleKind
import io.github.jack4b.shield.engine.call.RuleList
import io.github.jack4b.shield.engine.feed.RuleRecord
import io.github.jack4b.shield.engine.feed.RuleRecordList
import io.github.jack4b.shield.engine.feed.RuleRecordType
import io.github.jack4b.shield.engine.feed.RulesCsv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Czego dotyczy nowa reguła (wybór w formularzu). */
enum class RuleTarget { NUMBER, PREFIX, KEYWORD }

data class RulesUiState(
    val loaded: Boolean = false,
    val blocked: List<CallRule> = emptyList(),
    val allowed: List<CallRule> = emptyList(),
    val keywords: List<MessageRule> = emptyList(),
    val trustedSenders: List<MessageRule> = emptyList(),
) {
    val isEmpty: Boolean get() = blocked.isEmpty() && allowed.isEmpty() && keywords.isEmpty() && trustedSenders.isEmpty()
}

sealed interface RulesEvent {
    data class Added(val description: String) : RulesEvent
    data object Duplicate : RulesEvent
    data class Deleted(val rule: CallRule) : RulesEvent
    data class DeletedMessageRule(val rule: MessageRule) : RulesEvent
    data class Exported(val count: Int) : RulesEvent
    data class Imported(val added: Int, val existing: Int, val invalid: Int) : RulesEvent
    data class FileError(val message: String) : RulesEvent
}

/** Podgląd importu — pokazywany przed zapisem, żeby nic nie wpadło do reguł bez potwierdzenia. */
data class ImportPreview(val records: List<RuleRecord>, val skippedLines: List<Int>) {
    fun count(type: RuleRecordType) = records.count { it.type == type }
}

class RulesViewModel(
    private val calls: CallShieldRepository,
    private val messages: MessageShieldRepository,
    private val countryCode: () -> String,
    private val res: android.content.res.Resources,
) : ViewModel() {

    val uiState: StateFlow<RulesUiState> = combine(calls.rules, messages.rules) { callRules, messageRules ->
        RulesUiState(
            loaded = true,
            blocked = callRules.filter { it.list == RuleList.BLOCK },
            allowed = callRules.filter { it.list == RuleList.ALLOW },
            keywords = messageRules.filter { it.type == MessageRuleType.KEYWORD },
            trustedSenders = messageRules.filter { it.type == MessageRuleType.TRUSTED_SENDER },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RulesUiState())

    private val _events = Channel<RulesEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private val _pendingImport = MutableStateFlow<ImportPreview?>(null)
    val pendingImport: StateFlow<ImportPreview?> = _pendingImport.asStateFlow()

    /** Zapisuje wszystkie reguły do pliku wybranego przez użytkownika (SAF). */
    fun exportTo(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            val state = uiState.value
            val records = buildList {
                (state.blocked + state.allowed).forEach { rule ->
                    val list = if (rule.list == RuleList.BLOCK) RuleRecordList.BLOCK else RuleRecordList.ALLOW
                    if (rule.kind == RuleKind.NUMBER) {
                        add(RuleRecord(RuleRecordType.NUMBER, list, rule.value))
                    } else {
                        // Prefiksy numerów skróconych zapisujemy z "#", żeby import nie dokleił kodu kraju.
                        add(RuleRecord(RuleRecordType.PREFIX, list, if (rule.value.startsWith("+")) rule.value else "#${rule.value}"))
                    }
                }
                state.keywords.forEach { add(RuleRecord(RuleRecordType.KEYWORD, RuleRecordList.BLOCK, it.value)) }
                state.trustedSenders.forEach { add(RuleRecord(RuleRecordType.TRUSTED_SENDER, RuleRecordList.ALLOW, it.value)) }
            }
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    resolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(RulesCsv.write(records)) }
                        ?: error(res.getString(R.string.rv_cant_write))
                }
            }
            _events.send(result.fold({ RulesEvent.Exported(records.size) }, { RulesEvent.FileError(it.message ?: res.getString(R.string.rv_write_error)) }))
        }
    }

    /** Czyta plik i pokazuje podgląd; zapis dopiero po [confirmImport]. */
    fun previewImport(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            val text = runCatching {
                withContext(Dispatchers.IO) {
                    resolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readNBytesCompat(MAX_IMPORT_BYTES + 1)
                        if (bytes.size > MAX_IMPORT_BYTES) error(res.getString(R.string.rv_too_big))
                        bytes.decodeToString()
                    } ?: error(res.getString(R.string.rv_cant_open))
                }
            }.getOrElse {
                _events.send(RulesEvent.FileError(it.message ?: res.getString(R.string.rv_read_error)))
                return@launch
            }
            val parsed = RulesCsv.parse(text)
            if (parsed.records.isEmpty()) {
                _events.send(RulesEvent.FileError(res.getString(R.string.rv_no_rules)))
            } else {
                _pendingImport.value = ImportPreview(parsed.records, parsed.skippedLines)
            }
        }
    }

    fun cancelImport() {
        _pendingImport.value = null
    }

    fun confirmImport() {
        val preview = _pendingImport.value ?: return
        _pendingImport.value = null
        viewModelScope.launch {
            var added = 0
            var existing = 0
            var invalid = 0
            for (record in preview.records) {
                val list = if (record.list == RuleRecordList.ALLOW) RuleList.ALLOW else RuleList.BLOCK
                val result: Any? = when (record.type) {
                    RuleRecordType.NUMBER -> normalize(RuleTarget.NUMBER, record.value)?.let { calls.addRule(list, RuleKind.NUMBER, it) ?: Unit }
                    RuleRecordType.PREFIX -> normalize(RuleTarget.PREFIX, record.value)?.let { calls.addRule(list, RuleKind.PREFIX, it) ?: Unit }
                    RuleRecordType.KEYWORD -> normalize(RuleTarget.KEYWORD, record.value)?.let { messages.addRule(MessageRuleType.KEYWORD, it) ?: Unit }
                    RuleRecordType.TRUSTED_SENDER -> messages.addRule(MessageRuleType.TRUSTED_SENDER, record.value) ?: Unit
                }
                when (result) {
                    null -> invalid++
                    Unit -> existing++
                    else -> added++
                }
            }
            _events.send(RulesEvent.Imported(added, existing, invalid + preview.skippedLines.size))
        }
    }

    /** Podgląd na żywo: jak zostanie zapisany wpis. `null` = niepoprawny. */
    fun normalize(target: RuleTarget, input: String): String? {
        if (target == RuleTarget.KEYWORD) return input.trim().takeIf { it.length >= MIN_KEYWORD_LENGTH }
        val value = when (target) {
            RuleTarget.NUMBER -> PhoneNumbers.normalize(input, countryCode())
            else -> PhoneNumbers.normalizePrefix(input, countryCode())
        } ?: return null
        return value.takeIf { v -> v.count { it.isDigit() } >= MIN_DIGITS }
    }

    fun add(list: RuleList, target: RuleTarget, input: String) {
        val value = normalize(target, input) ?: return
        viewModelScope.launch {
            val description = when (target) {
                RuleTarget.KEYWORD -> messages.addRule(MessageRuleType.KEYWORD, value)?.let { res.getString(R.string.rv_word, it.value) }
                else -> {
                    val kind = if (target == RuleTarget.NUMBER) RuleKind.NUMBER else RuleKind.PREFIX
                    calls.addRule(list, kind, value)?.let { RuleFormat.describe(res, it) }
                }
            }
            _events.send(if (description != null) RulesEvent.Added(description) else RulesEvent.Duplicate)
        }
    }

    fun delete(rule: CallRule) {
        viewModelScope.launch {
            calls.deleteRule(rule)
            _events.send(RulesEvent.Deleted(rule))
        }
    }

    fun restore(rule: CallRule) {
        viewModelScope.launch { calls.restoreRule(rule) }
    }

    fun delete(rule: MessageRule) {
        viewModelScope.launch {
            messages.deleteRule(rule)
            _events.send(RulesEvent.DeletedMessageRule(rule))
        }
    }

    fun restore(rule: MessageRule) {
        viewModelScope.launch { messages.restoreRule(rule) }
    }

    companion object {
        /** Prefiks "+4" albo numer "11" to raczej pomyłka niż intencja. */
        const val MIN_DIGITS = 3
        /** Krótsze słowa ("za", "do") dawałyby same fałszywe alarmy. */
        const val MIN_KEYWORD_LENGTH = 3
        const val MAX_IMPORT_BYTES = 1024 * 1024

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ShieldApp
                val c = app.container
                RulesViewModel(c.callShieldRepository, c.messageShieldRepository, c.countryCodeProvider::current, app.resources)
            }
        }
    }
}

/** `readNBytes` jest dopiero od API 33 — prosta wersja z limitem. */
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (out.size() < limit) {
        val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
