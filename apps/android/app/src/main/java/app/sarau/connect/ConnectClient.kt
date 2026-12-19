package app.sarau.connect

import android.util.Log
import app.sarau.data.SarauApi
import app.sarau.data.SarauConfig
import app.sarau.model.ClientMessage
import app.sarau.model.DeviceCapabilities
import app.sarau.model.PROTOCOL_VERSION
import app.sarau.model.ServerMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

enum class ConnectionState {
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTED,
}

class ConnectClient(
    private val api: SarauApi,
    private val scope: CoroutineScope,
) {
    private val wsClient = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val _state = MutableStateFlow(ConnectionState.DISCONNECTED)
    val state: StateFlow<ConnectionState> = _state

    private val _messages = MutableSharedFlow<ServerMessage>(extraBufferCapacity = 64)
    val messages: SharedFlow<ServerMessage> = _messages

    @Volatile private var activeSocket: WebSocket? = null
    @Volatile private var currentConfig: SarauConfig? = null
    @Volatile private var stopped = true
    private var retryMs = 1000L
    private var reconnectJob: Job? = null
    private var pingJob: Job? = null

    fun start(config: SarauConfig) {
        stop()
        currentConfig = config
        stopped = false
        retryMs = 1000L
        open(config, isRetry = false)
    }

    fun stop() {
        stopped = true
        reconnectJob?.cancel()
        reconnectJob = null
        pingJob?.cancel()
        pingJob = null
        activeSocket?.close(1000, "client shutdown")
        activeSocket = null
        _state.value = ConnectionState.DISCONNECTED
    }

    fun send(message: ClientMessage): Boolean {
        val socket = activeSocket ?: return false
        return runCatching {
            socket.send(api.json.encodeToString(ClientMessage.serializer(), message))
        }.getOrDefault(false)
    }

    private fun open(config: SarauConfig, isRetry: Boolean) {
        if (stopped) return
        _state.value = if (isRetry) ConnectionState.RECONNECTING else ConnectionState.CONNECTING

        val req = Request.Builder().url(api.wsUrl(config)).build()
        val socket = wsClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (stopped || activeSocket !== webSocket) return
                retryMs = 1000L
                send(
                    ClientMessage.Hello(
                        protocolVersion = PROTOCOL_VERSION,
                        deviceId = config.deviceId,
                        name = config.deviceName,
                        kind = config.deviceKind,
                        capabilities = DeviceCapabilities(canPlayAudio = true, canControlVolume = true),
                    )
                )
                _state.value = ConnectionState.CONNECTED
                pingJob?.cancel()
                pingJob = scope.launch {
                    while (isActive && !stopped) {
                        delay(20_000)
                        send(ClientMessage.Ping(System.currentTimeMillis()))
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (stopped || activeSocket !== webSocket) return
                runCatching {
                    api.json.decodeFromString(ServerMessage.serializer(), text)
                }.onSuccess { msg ->
                    _messages.tryEmit(msg)
                }.onFailure { err ->
                    Log.w("SarauConnect", "failed to decode server message: ${err.message}", err)
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (activeSocket === webSocket) activeSocket = null
                pingJob?.cancel()
                if (!stopped) scheduleReconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (activeSocket === webSocket) activeSocket = null
                pingJob?.cancel()
                if (!stopped) scheduleReconnect()
            }
        })
        activeSocket = socket
    }

    private fun scheduleReconnect() {
        val cfg = currentConfig ?: return
        val delayMs = retryMs
        retryMs = (retryMs * 1.75).toLong().coerceAtMost(10_000L)
        _state.value = ConnectionState.RECONNECTING
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(delayMs)
            open(cfg, isRetry = true)
        }
    }
}
