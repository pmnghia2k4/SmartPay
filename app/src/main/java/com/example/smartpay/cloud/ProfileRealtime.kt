package com.example.smartpay.cloud

import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Phoenix JSON v1. Only a Postgres UPDATE from our own filtered subscription can lock the wallet. */
internal object ProfileRealtime {
    private const val TOPIC = "realtime:smartpay-account"
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build()
    }

    private fun message(topic: String, event: String, ref: String, payload: JSONObject) =
        JSONObject().put("topic", topic).put("event", event).put("ref", ref).put("payload", payload)

    fun join(account: AccountSession): String {
        val filter = JSONObject().put("event", "UPDATE").put("schema", "public")
            .put("table", "profiles").put("filter", "user_id=eq." + account.id)
        val config = JSONObject().put("postgres_changes", JSONArray().put(filter))
            .put("broadcast", JSONObject().put("self", false).put("ack", false))
            .put("presence", JSONObject().put("enabled", false).put("key", ""))
            .put("private", false)
        return message(TOPIC, "phx_join", "1", JSONObject().put("config", config)
            .put("access_token", account.access)).put("join_ref", "1").toString()
    }

    enum class Signal { READY, LOCKED, RECONNECT, IGNORE }

    fun signal(frame: JSONObject, owner: String): Signal {
        if (frame.optString("topic") != TOPIC) return Signal.IGNORE
        val payload = frame.optJSONObject("payload") ?: return Signal.IGNORE
        return when (frame.optString("event")) {
            "postgres_changes" -> {
                val change = payload.optJSONObject("data") ?: return Signal.IGNORE
                val row = change.optJSONObject("record") ?: return Signal.IGNORE
                val disabled = when (row.opt("is_active")) {
                    false, "false", "f" -> true
                    else -> false
                }
                if (change.optString("schema") == "public" && change.optString("table") == "profiles" &&
                    change.optString("type") == "UPDATE" && row.optString("user_id") == owner &&
                    disabled) Signal.LOCKED else Signal.IGNORE
            }
            "system" -> when {
                payload.optString("status") != "ok" -> Signal.RECONNECT
                payload.optString("extension") == "postgres_changes" -> Signal.READY
                else -> Signal.IGNORE
            }
            "phx_reply" -> if (payload.optString("status") == "ok") Signal.IGNORE else Signal.RECONNECT
            "phx_error", "phx_close" -> Signal.RECONNECT
            else -> Signal.IGNORE
        }
    }

    // A single connection. The monitor reopens it after an error or before JWT expiration.
    suspend fun listen(account: AccountSession, onReady: () -> Unit): Boolean {
        val request = Request.Builder().url(SupabaseApi.URL_ROOT + "/realtime/v1/websocket?apikey=" +
            SupabaseApi.PUBLIC_KEY + "&vsn=1.0.0").build()
        val ended = CompletableDeferred<Boolean>()
        val ready = CompletableDeferred<Unit>()
        val listener = object : WebSocketListener() {
            @Volatile var waitingFor: String? = null
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!webSocket.send(join(account))) ended.complete(false)
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = runCatching { JSONObject(text) }.getOrNull() ?: return
                if (frame.optString("topic") == "phoenix" && frame.optString("event") == "phx_reply" &&
                    frame.optString("ref") == waitingFor) waitingFor = null
                when (signal(frame, account.id)) {
                    Signal.READY -> if (ready.complete(Unit)) {
                        Log.d("SmartPayRealtime", "Profile subscription ready")
                        onReady()
                    }
                    Signal.LOCKED -> ended.complete(true)
                    Signal.RECONNECT -> {
                        Log.d("SmartPayRealtime", "Profile channel interrupted, retrying")
                        ended.complete(false)
                    }
                    Signal.IGNORE -> Unit
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { ended.complete(false) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { ended.complete(false) }
        }
        val socket = client.newWebSocket(request, listener)
        try {
            var ref = 1L
            while (true) {
                val result = withTimeoutOrNull(if (ready.isCompleted) 20_000L else 12_000L) { ended.await() }
                if (result != null) return result
                if (!ready.isCompleted || listener.waitingFor != null) return false
                val id = (++ref).toString()
                listener.waitingFor = id
                if (!socket.send(message("phoenix", "heartbeat", id, JSONObject()).toString())) return false
            }
        } finally {
            socket.cancel()
        }
    }
}
