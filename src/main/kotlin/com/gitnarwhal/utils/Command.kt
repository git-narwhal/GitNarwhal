package com.gitnarwhal.utils

import java.io.File
import java.nio.file.Path

class Command(vararg command: String, path: String = "./") {

    //region Class fields/properties

    //region execute output
    var output: String = ""
        private set

    var success: Boolean = false
        private set

    var code:Int = -1
        private set
    //endregion

    private lateinit var workingDirFile: File
    var workingDir: String
        get() = workingDirFile.absolutePath.toString()
        set(value) {
            workingDirFile = Path.of(value).toAbsolutePath().toFile()
        }

    init {
        workingDir = path
    }


    private val commandParts = ArrayList(commandToCommandParts(*command))
    //endregion


    //region Private helper functions
    /**
     * `git status` & co. rewrite the index just to refresh cached stat info, taking
     * `.git/index.lock`: a background refresh could then make a running pull fail with
     * "Unable to create index.lock". GIT_OPTIONAL_LOCKS=0 disables those writes only;
     * commands that must modify the index still lock it. Set for git alone, so that
     * terminals/editors we launch don't inherit it.
     */
    private fun processBuilder(directory: File) = ProcessBuilder(commandParts).directory(directory).also {
        val program = commandParts.firstOrNull()?.let { part -> File(part).nameWithoutExtension }
        if (program.equals("git", ignoreCase = true)) it.environment()["GIT_OPTIONAL_LOCKS"] = "0"
    }

    private fun commandToCommandParts(vararg command: String): List<String> {
        var output = command.toList()
        if(command.size == 1){
            output = command[0].trim().split(" ")
        }
        return output
    }
    //endregion

    fun execute(path: String? = null, onLine: ((String) -> Unit)? = null): Command {
        var realWorkingDirectory = workingDirFile
        if (path != null) realWorkingDirectory = Path.of(path).toAbsolutePath().toFile()

        val process = processBuilder(realWorkingDirectory).redirectErrorStream(true).start()

        if (onLine != null) {
            val sb = StringBuilder()
            process.inputStream.bufferedReader().forEachLine { line ->
                sb.appendLine(line)
                onLine(line)
            }
            output = sb.toString().trim()
        } else {
            output = String(process.inputStream.readAllBytes()).trim()
        }

        process.waitFor()
        code = process.exitValue()
        success = code == 0
        return this
    }

    /** Runs the command and returns raw stdout bytes (stderr discarded), or null on non-zero exit. */
    fun executeBytes(): ByteArray? {
        val process = processBuilder(workingDirFile)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val bytes = process.inputStream.readAllBytes()
        code = process.waitFor()
        success = code == 0
        return if (success) bytes else null
    }

    operator fun plus(parameters: String): Command {
        //returns a new command with appended parameters
        return Command(
                *with(ArrayList(commandParts)){
                    addAll(commandToCommandParts(parameters))
                    toTypedArray()
                }
        )
    }

    override fun toString(): String {
        return commandParts.joinToString (" ")
    }


    companion object{
        /**
         * Builds a command routed through the platform shell so that PATHEXT and
         * `.cmd`/`.bat` launchers (e.g. VS Code's `code.cmd`) resolve exactly like a
         * real terminal. ProcessBuilder on Windows only finds `.exe` on the PATH — a
         * bare `code` raises "CreateProcess error=2". `cmd /c code …` fixes it.
         * Non-Windows platforms resolve bare names natively, so [args] is used as-is.
         */
        fun shell(vararg args: String): Command =
            if (OS.CURRENT == OS.WINDOWS) Command("cmd", "/c", *args) else Command(*args)

        fun find(command: String): Command? {
            val where = Command(OS.WHERE, command).execute()
            if (where.success && where.output.isNotEmpty()) {
                val firstLine = where.output.lines().firstOrNull()?.trim().orEmpty()
                if (firstLine.isNotEmpty() && File(firstLine).exists()) {
                    val resolved = Command()
                    resolved.commandParts.add(firstLine)
                    return resolved
                }
            }
            return null
        }
    }

}


