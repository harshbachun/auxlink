package com.auxlink.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small in-memory + on-disk event log. Persisted so a field test can be read back afterwards. */
object EventLog {
    data class Entry(val time: Long, val tag: String, val msg: String) {
        fun line(): String = "${FMT.get()!!.format(Date(time))} [$tag] $msg"
    }

    private val FMT = ThreadLocal.withInitial { SimpleDateFormat("MM-dd HH:mm:ss", Locale.US) }
    private const val MAX = 400
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries
    private var file: File? = null

    fun init(context: Context) {
        file = File(context.filesDir, "auxlink-events.log")
    }

    @Synchronized
    fun log(tag: String, msg: String) {
        Log.i("AuxLink/$tag", msg)
        val e = Entry(System.currentTimeMillis(), tag, msg)
        _entries.value = (_entries.value + e).takeLast(MAX)
        file?.let { f ->
            runCatching {
                if (f.length() > 512 * 1024) f.writeText("")
                f.appendText(e.line() + "\n")
            }
        }
    }

    fun persistedText(): String = file?.takeIf { it.exists() }?.readText() ?: ""
}
