package com.gitnarwhal.utils

import java.io.File
import java.time.LocalDateTime
import kotlin.concurrent.thread

/**
 * Guarantees that the JVM dies once shutdown has started.
 *
 * On Windows, AWT answers WM_QUERYENDSESSION by starting a JVM exit and then never
 * returns from WM_ENDSESSION, counting on the VM to halt the process. If anything in
 * that exit hangs (e.g. the toolkit disposal), the process stays alive forever and
 * Windows lists it as "preventing shutdown". So once shutdown hooks start running we
 * give the exit a few seconds, then record what every thread was doing and halt.
 */
object ShutdownWatchdog {
    private const val TIMEOUT_MS = 2000L

    fun install(
        dumpFile: File = File(System.getProperty("user.home"), ".gitnarwhal-shutdown-hang.txt"),
        timeoutMs: Long = TIMEOUT_MS,
    ) {
        Runtime.getRuntime().addShutdownHook(Thread({
            arm(dumpFile, timeoutMs) { Runtime.getRuntime().halt(0) }
        }, "gitnarwhal-shutdown-watchdog-hook"))
    }

    /** Starts the countdown without blocking: a healthy exit must not wait for it. */
    internal fun arm(dumpFile: File, timeoutMs: Long, halt: () -> Unit): Thread =
        thread(isDaemon = true, name = "gitnarwhal-shutdown-watchdog") {
            try {
                Thread.sleep(timeoutMs)
                dumpFile.writeText(threadDump(timeoutMs))
            } catch (t: Throwable) {
                System.err.println("ShutdownWatchdog: ${t.message}")
            } finally {
                halt()
            }
        }

    internal fun threadDump(timeoutMs: Long): String = buildString {
        appendLine("JVM still alive ${timeoutMs}ms after shutdown started (${LocalDateTime.now()}), halting.")
        appendLine("GitNarwhal ${UpdateService.currentVersion}, Java ${System.getProperty("java.version")}")
        for ((t, stack) in Thread.getAllStackTraces()) {
            appendLine()
            appendLine("\"${t.name}\" daemon=${t.isDaemon} state=${t.state}")
            stack.forEach { appendLine("    at $it") }
        }
    }
}
