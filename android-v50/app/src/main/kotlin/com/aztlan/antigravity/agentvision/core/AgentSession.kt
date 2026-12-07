package com.aztlan.antigravity.agentvision.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One persistent session. Voice/text, camera frames, screen frames and UI context are all
 * independent producers feeding the same event channel; the provider is never reconnected
 * when a stream starts or stops. Create a new session to restart.
 */
class AgentSession(
    private val provider: AgentProvider,
    private val scope: CoroutineScope,
) {
    enum class State { IDLE, CONNECTING, ACTIVE, ERROR, STOPPED }

    private val events = Channel<AgentEvent>(Channel.UNLIMITED)
    private val _responses = MutableSharedFlow<AgentResponse>(extraBufferCapacity = 64)
    private val _state = MutableStateFlow(State.IDLE)
    private var job: Job? = null

    val responses: SharedFlow<AgentResponse> = _responses
    val state: StateFlow<State> = _state

    fun start() {
        if (job != null) return
        _state.value = State.CONNECTING
        job = scope.launch {
            // subscribe before connecting so no early response is lost
            val collector = launch(start = CoroutineStart.UNDISPATCHED) {
                provider.responses().collect { _responses.emit(it) }
            }
            try {
                provider.connect()
                _state.value = State.ACTIVE
                for (event in events) {
                    try {
                        when (event) {
                            is AgentEvent.UserMessage -> provider.sendText(event.text)
                            is AgentEvent.Frame -> provider.sendFrame(event.frame)
                            is AgentEvent.Context -> provider.sendContext(event.text)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        _responses.emit(AgentResponse.Error(t.message ?: t.toString()))
                    }
                }
                _state.value = State.STOPPED
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _responses.emit(AgentResponse.Error(t.message ?: t.toString()))
                _state.value = State.ERROR
            } finally {
                collector.cancel()
                withContext(NonCancellable) { runCatching { provider.disconnect() } }
            }
        }
    }

    fun send(event: AgentEvent) {
        events.trySend(event)
    }

    fun stop() {
        events.close()
    }
}
