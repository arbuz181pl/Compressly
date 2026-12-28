package com.compressly

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import com.compressly.ui.CompresslyRoot

class MainActivity : ComponentActivity() {

    private var showQueue by mutableStateOf(false)
    private var incoming by mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always bright, so the system icons are always dark.
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) receive(intent)
        setContent {
            CompresslyRoot(
                incoming = incoming,
                onIncomingHandled = { incoming = emptyList() },
                showQueue = showQueue,
                onQueueShown = { showQueue = false },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        incoming = intent.videos()
        showQueue = intent.action == ACTION_SHOW_QUEUE
    }

    private fun Intent.videos(): List<Uri> = when (action) {
        Intent.ACTION_VIEW, Intent.ACTION_EDIT -> listOfNotNull(data)
        Intent.ACTION_SEND ->
            listOfNotNull(IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> emptyList()
    }.filter { it.scheme == "content" }

    companion object {
        /** Sent by the "saved" and "not saved" notifications. */
        const val ACTION_SHOW_QUEUE = "com.compressly.action.SHOW_QUEUE"
    }
}
