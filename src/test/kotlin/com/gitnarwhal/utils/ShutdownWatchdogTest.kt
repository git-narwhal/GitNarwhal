package com.gitnarwhal.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** Entry point for a child JVM whose shutdown hangs forever unless the watchdog works. */
object HangingShutdownApp {
    @JvmStatic
    fun main(args: Array<String>) {
        ShutdownWatchdog.install(File(args[0]), timeoutMs = 500)
        Runtime.getRuntime().addShutdownHook(Thread({ Thread.sleep(Long.MAX_VALUE) }, "stuck-hook"))
        exitProcess(3)
    }
}

class ShutdownWatchdogTest {

    @TempDir
    lateinit var dir: File

    @Test
    fun `arm dumps threads and halts after the timeout`() {
        val dump = File(dir, "dump.txt")
        var halts = 0
        ShutdownWatchdog.arm(dump, 10) { halts++ }.join(5000)
        assertEquals(1, halts)
        assertTrue(dump.readText().contains("gitnarwhal-shutdown-watchdog"))
    }

    @Test
    fun `halts even if the dump cannot be written`() {
        var halts = 0
        ShutdownWatchdog.arm(dir, 10) { halts++ }.join(5000)
        assertEquals(1, halts)
    }

    @Test
    fun `a JVM with a stuck shutdown hook is terminated`() {
        val dump = File(dir, "hang.txt")
        val java = File(System.getProperty("java.home"), "bin/java").path
        val process = ProcessBuilder(
            java, "-cp", System.getProperty("java.class.path"),
            HangingShutdownApp::class.java.name, dump.path,
        ).redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "JVM did not terminate")
            assertEquals(0, process.exitValue())
            assertTrue(dump.readText().contains("stuck-hook"))
        } finally {
            process.destroyForcibly()
        }
    }
}
