package com.github.nacabaro.vbhelper.diagnostics

import android.content.Context
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/**
 * Appends editor diagnostics under filesDir/debug and keeps the last operation
 * in a small file that is replaced before each risky step.
 * A logging failure is ignored so the diagnostic writer cannot close the app.
 */
object CrashDebugLog {
    private const val DIRECTORY = "debug"
    private const val LOG_FILE = "crash_debug.txt"
    private const val STATE_FILE = "editor_last_operation.txt"
    private const val MAX_LOG_BYTES = 128 * 1024
    private val lock = Any()
    private val timestampFormat = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    fun install(context: Context) {
        val appContext = context.applicationContext
        val current = Thread.getDefaultUncaughtExceptionHandler()
        if (current is RecordingHandler) {
            return
        }
        Thread.setDefaultUncaughtExceptionHandler(RecordingHandler(appContext, current))
    }

    fun logFile(context: Context): File = File(debugDir(context), LOG_FILE)

    fun stateFile(context: Context): File = File(debugDir(context), STATE_FILE)

    fun operation(
        context: Context,
        event: String,
        phase: String,
        characterId: Long?,
        deviceType: String?,
        detail: String? = null,
        screen: String = "DigimonEditor",
    ) {
        writeSafely(context) { appContext ->
            val entry = formatEntry(
                context = appContext,
                screen = screen,
                event = event,
                phase = phase,
                characterId = characterId,
                deviceType = deviceType,
                detail = detail,
                throwable = null,
            )
            overwrite(stateFile(appContext), entry)
            append(logFile(appContext), entry)
        }
    }

    fun noteState(
        context: Context,
        event: String,
        phase: String,
        characterId: Long?,
        deviceType: String?,
        detail: String?,
        screen: String = "DigimonEditor",
    ) {
        writeSafely(context) { appContext ->
            overwrite(
                stateFile(appContext),
                formatEntry(
                    context = appContext,
                    screen = screen,
                    event = event,
                    phase = phase,
                    characterId = characterId,
                    deviceType = deviceType,
                    detail = detail,
                    throwable = null,
                ),
            )
        }
    }

    fun failure(
        context: Context,
        event: String,
        phase: String,
        characterId: Long?,
        deviceType: String?,
        throwable: Throwable,
        screen: String = "DigimonEditor",
    ) {
        writeSafely(context) { appContext ->
            val entry = formatEntry(
                context = appContext,
                screen = screen,
                event = event,
                phase = phase,
                characterId = characterId,
                deviceType = deviceType,
                detail = null,
                throwable = throwable,
            )
            overwrite(stateFile(appContext), entry)
            append(logFile(appContext), entry)
        }
    }

    fun readForDisplay(context: Context): String {
        val appContext = context.applicationContext
        val state = readText(stateFile(appContext))
        val log = readText(logFile(appContext))
        return buildString {
            appendLine("Last editor operation")
            appendLine(state ?: "(none)")
            appendLine()
            appendLine("crash_debug.txt")
            appendLine(log ?: "(none)")
        }
    }

    private fun writeSafely(context: Context, block: (Context) -> Unit) {
        try {
            val appContext = context.applicationContext
            synchronized(lock) {
                block(appContext)
            }
        } catch (_: Throwable) {
            // A diagnostic write must not become a second crash.
        }
    }

    private fun debugDir(context: Context): File {
        return File(context.applicationContext.filesDir, DIRECTORY)
    }

    private fun formatEntry(
        context: Context,
        screen: String,
        event: String,
        phase: String,
        characterId: Long?,
        deviceType: String?,
        detail: String?,
        throwable: Throwable?,
    ): String {
        return buildString {
            appendLine("---")
            appendLine("timestamp=${OffsetDateTime.now().format(timestampFormat)}")
            appendLine("version=${versionName(context)}")
            appendLine("screen=$screen")
            appendLine("phase=$phase")
            appendLine("event=$event")
            appendLine("characterId=${characterId?.toString() ?: "none"}")
            appendLine("deviceType=${deviceType ?: "unknown"}")
            if (!detail.isNullOrBlank()) {
                appendLine("detail=$detail")
            }
            if (throwable != null) {
                appendLine("exception=${throwable.javaClass.name}")
                appendLine("message=${throwable.message ?: ""}")
                appendLine(stackTrace(throwable))
            }
        }
    }

    private fun versionName(context: Context): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.versionName ?: "unknown"
        } catch (_: Throwable) {
            "unknown"
        }
    }

    private fun stackTrace(throwable: Throwable): String {
        val writer = StringWriter()
        throwable.printStackTrace(PrintWriter(writer))
        return writer.toString().take(12_000)
    }

    private fun overwrite(file: File, text: String) {
        file.parentFile?.mkdirs()
        FileOutputStream(file, false).use { stream ->
            stream.write(text.toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
    }

    private fun append(file: File, text: String) {
        file.parentFile?.mkdirs()
        FileOutputStream(file, true).use { stream ->
            stream.write(text.toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
        trimIfNeeded(file)
    }

    private fun trimIfNeeded(file: File) {
        if (file.length() <= MAX_LOG_BYTES) {
            return
        }
        val bytes = file.readBytes()
        var cut = (bytes.size - (MAX_LOG_BYTES / 2)).coerceAtLeast(0)
        while (cut < bytes.size && bytes[cut] != '\n'.code.toByte()) {
            cut++
        }
        if (cut >= bytes.size) {
            return
        }
        overwrite(file, bytes.copyOfRange(cut, bytes.size).toString(Charsets.UTF_8))
    }

    private fun readText(file: File): String? {
        if (!file.exists()) {
            return null
        }
        return file.readText(Charsets.UTF_8)
    }

    private class RecordingHandler(
        private val appContext: Context,
        private val previous: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, throwable: Throwable) {
            try {
                val lastOperation = readText(stateFile(appContext))
                failure(
                    context = appContext,
                    event = "Operation failed",
                    phase = "fatal",
                    characterId = null,
                    deviceType = null,
                    throwable = throwable,
                    screen = "process:${thread.name}",
                )
                if (!lastOperation.isNullOrBlank()) {
                    writeSafely(appContext) {
                        append(logFile(appContext), "lastEditorOperation:\n$lastOperation\n")
                    }
                }
            } catch (_: Throwable) {
                // Keep the original crash path even when the log cannot be written.
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
