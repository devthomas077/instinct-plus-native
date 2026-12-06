package com.thomas0maged.relay.push

import com.thomas0maged.relay.ai.Http
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

class RelaySocket(
    private val wsUrl: String,
    private val onFrame: (String) -> Unit,
    private val onDown: (String) -> Unit,
    private val onUp: () -> Unit
) {
    private val client = Http.client.newBuilder()
        .pingInterval(30, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    var connected: Boolean = false
        private set

    fun open() {
        val req = Request.Builder().url(wsUrl).build()
        socket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connected = true
                webSocket.send("{\"type\":\"hello\"}")
                onUp()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                onFrame(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                connected = false
                socket = null
                onDown(t.message ?: "socket failed")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                connected = false
                socket = null
                onDown("closed " + code + " " + reason)
            }
        })
    }

    fun close() {
        connected = false
        socket?.close(1000, "bye")
        socket = null
    }
}
