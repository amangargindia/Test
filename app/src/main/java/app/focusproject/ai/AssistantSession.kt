package app.focusproject.ai

import app.focusproject.FocusApp
import app.focusproject.data.AssistantChat
import app.focusproject.data.newId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/**
 * The open conversation, kept by the view model so it keeps working while the user leaves the screen.
 */
class AssistantSession(app: FocusApp, private val scope: CoroutineScope) {
    val assistant = Assistant(app)

    data class Approval(val name: String, val args: JsonObject, val answer: CompletableDeferred<Boolean>)

    private val _chatId = MutableStateFlow(newId())
    val chatId: StateFlow<String> = _chatId
    private val _messages = MutableStateFlow<List<JsonObject>>(emptyList())
    val messages: StateFlow<List<JsonObject>> = _messages
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _approval = MutableStateFlow<Approval?>(null)
    val approval: StateFlow<Approval?> = _approval
    private var job: Job? = null
    /** What is being typed to the assistant: it stays when its panel is closed. */
    var draft = ""

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty() || _busy.value) return
        _busy.value = true; _error.value = null
        val id = _chatId.value
        job = scope.launch {
            try {
                assistant.send(id, _messages.value, t,
                    onStep = { s ->
                        _status.value = when (s) {
                            is Assistant.Step.Thinking -> if (s.round == 1) "Thinking" else "Working (step ${s.round})"
                            is Assistant.Step.Tool -> Assistant.label(s.name, s.args)
                        }
                    },
                    onHistory = { if (_chatId.value == id) _messages.value = it },
                    approve = { name, args ->
                        val a = Approval(name, args, CompletableDeferred())
                        _approval.value = a
                        try { a.answer.await() } finally { _approval.value = null }
                    })
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (e: Throwable) {
                _error.value = e.message ?: "Something went wrong"
            } finally {
                _busy.value = false; _status.value = null
            }
        }
    }

    fun answer(ok: Boolean) { _approval.value?.answer?.complete(ok) }

    fun stop() { job?.cancel(); _approval.value?.answer?.complete(false); _busy.value = false; _status.value = null }

    fun newChat() { stop(); _chatId.value = newId(); _messages.value = emptyList(); _error.value = null }

    fun open(chat: AssistantChat) { stop(); _chatId.value = chat.id; _messages.value = Assistant.parse(chat.messages); _error.value = null }

    fun clearError() { _error.value = null }
}
