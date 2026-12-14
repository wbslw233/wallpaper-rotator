package com.rotato.wallpaper.util

import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 内存环形缓冲 + 文件落盘，方便在 App 内直接看诊断日志。 */
object EventLog {
    private const val TAG = "Rotato"
    private const val MAX_LINES = 300
    private const val MAX_FILE = 256 * 1024

    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
    private val buffer = ArrayDeque<String>()
    private val lock = Any()
    private var file: File? = null

    fun init(dir: File) {
        synchronized(lock) { file = File(dir, "events.log") }
    }

    fun i(msg: String) = write("I", msg)
    fun w(msg: String) = write("W", msg)
    fun e(msg: String, t: Throwable? = null) =
        write("E", msg + (t?.let { " :: ${it.javaClass.simpleName}: ${it.message}" } ?: ""))

    private fun write(level: String, msg: String) {
        val line = "${fmt.format(Date())} $level $msg"
        if (level == "E") Log.e(TAG, msg) else Log.i(TAG, msg)
        synchronized(lock) {
            buffer.addLast(line)
            while (buffer.size > MAX_LINES) buffer.removeFirst()
            runCatching {
                val f = file
                if (f != null) {
                    f.appendText(line + "\n")
                    if (f.length() > MAX_FILE) {
                        val tail = f.readLines().takeLast(MAX_LINES)
                        f.writeText(tail.joinToString("\n", postfix = "\n"))
                    }
                }
            }
        }
    }

    fun lines(n: Int = 40): List<String> = synchronized(lock) { buffer.toList().takeLast(n).reversed() }

    fun dump(): String = synchronized(lock) { buffer.joinToString("\n") }
}
