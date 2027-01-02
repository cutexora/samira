package com.sia.assistant.agent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Receives command results from Termux's RunCommandService (via our PendingIntent)
 * and routes them to the waiting AgentTools call by request id.
 */
class TermuxResultReceiver : BroadcastReceiver() {

    data class RawResult(
        val stdout: String,
        val stderr: String,
        val exitCode: Int,
        val errmsg: String?
    )

    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent == null) return
        val reqId = intent.getIntExtra(EXTRA_REQ, -1)
        val cb = callbacks.remove(reqId) ?: return
        val bundle: Bundle? = intent.getBundleExtra("result")
        val res = if (bundle != null) {
            val out = bundle.getString("stdout").orEmpty()
            val err = bundle.getString("stderr").orEmpty()
            val exit = if (bundle.containsKey("exitCode")) bundle.getInt("exitCode") else -1
            val errmsg = bundle.getString("errmsg")
            RawResult(out, err, exit, errmsg)
        } else {
            RawResult("", "", -1, "No result bundle returned by Termux")
        }
        runCatching { cb(res) }
    }

    companion object {
        const val EXTRA_REQ = "sia_req_id"
        private val callbacks = ConcurrentHashMap<Int, (RawResult) -> Unit>()
        private val seq = AtomicInteger(2000)

        fun nextId(): Int = seq.incrementAndGet()

        fun register(id: Int, cb: (RawResult) -> Unit) {
            callbacks[id] = cb
        }

        fun unregister(id: Int) {
            callbacks.remove(id)
        }
    }
}
