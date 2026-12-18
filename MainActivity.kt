package com.asyousay.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var engine: Engine? = null
    private var chat: Conversation? = null
    private var ready = false
    private var history = ""
    private lateinit var log: TextView
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 80, 24, 24) }
        val top = LinearLayout(this)
        val pick = Button(this).apply { text = "Choose model" }
        val fresh = Button(this).apply { text = "New chat" }
        top.addView(pick); top.addView(fresh)
        log = TextView(this).apply { textSize = 16f; setTextIsSelectable(true) }
        scroll = ScrollView(this).apply { addView(log) }
        input = EditText(this).apply { hint = "Say something"; maxLines = 4 }
        val send = Button(this).apply { text = "Send" }
        val bottom = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bottom.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bottom.addView(send)
        root.addView(top)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(bottom)
        setContentView(root)

        pick.setOnClickListener {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "*/*"; addCategory(Intent.CATEGORY_OPENABLE) }, 1)
        }
        fresh.setOnClickListener {
            if (ready) { chat?.close(); chat = engine?.createConversation(); history = ""; show("") }
        }
        send.setOnClickListener { sendMessage() }
        if (File(filesDir, "model.litertlm").exists()) loadModel() else show("Tap Choose model and pick a .litertlm file.")
    }

    private fun show(text: String) = runOnUiThread { log.text = text; scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) } }

    private fun loadModel() {
        ready = false
        show("Loading model, please wait...")
        scope.launch {
            try {
                chat?.close(); engine?.close()
                val e = Engine(EngineConfig(modelPath = File(filesDir, "model.litertlm").path, backend = Backend.CPU(), cacheDir = cacheDir.path))
                e.initialize()
                engine = e; chat = e.createConversation(); ready = true
                show("As You Say is ready.\n\n")
            } catch (ex: Throwable) {
                show("Could not load the model: ${ex.message}")
            }
        }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        val uri = data?.data
        if (req != 1 || res != RESULT_OK || uri == null) return
        show("Copying model...")
        scope.launch {
            try {
                contentResolver.openInputStream(uri)!!.use { i -> File(filesDir, "model.litertlm").outputStream().use { o -> i.copyTo(o) } }
                loadModel()
            } catch (ex: Throwable) { show("Could not copy the file: ${ex.message}") }
        }
    }

    private fun sendMessage() {
        val text = input.text.toString().trim()
        val c = chat
        if (text.isEmpty() || !ready || c == null) return
        input.setText(""); ready = false
        history += "You: $text\n\nAs You Say: "
        show(history)
        scope.launch {
            val reply = StringBuilder()
            try {
                c.sendMessageAsync(text).collect { reply.append(it.toString()); show(history + reply) }
            } catch (ex: Throwable) { reply.append("\n[Error: ${ex.message}]") }
            history += reply.toString() + "\n\n"
            show(history); ready = true
        }
    }

    override fun onDestroy() { chat?.close(); engine?.close(); super.onDestroy() }
}
