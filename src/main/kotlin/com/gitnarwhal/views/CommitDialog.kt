package com.gitnarwhal.views

import com.gitnarwhal.backend.Git
import com.gitnarwhal.utils.Command
import java.awt.BorderLayout
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.GridLayout
import java.awt.Window
import javax.swing.*

/**
 * Modal commit dialog: shows staged + unstaged files, lets the user stage/unstage,
 * captures a commit message, and invokes `git commit -m`. On success, calls
 * [onSuccess] (the host repo tab refreshes itself).
 */
class CommitDialog(
    owner: Window?,
    private val git: Git,
    private val onSuccess: () -> Unit
) : JDialog(owner, "Commit", ModalityType.APPLICATION_MODAL) {

    private val stagedModel   = DefaultListModel<String>()
    private val unstagedModel = DefaultListModel<String>()
    private val stagedList   = JList(stagedModel).apply { cellRenderer = FileStatusCellRenderer() }
    private val unstagedList = JList(unstagedModel).apply { cellRenderer = FileStatusCellRenderer() }
    private val messageArea = JTextArea(6, 60).apply { lineWrap = true; wrapStyleWord = true }
    private val commitBtn  = JButton("Commit")
    private val amendCheck = JCheckBox("Amend previous commit")
    private val pushCheck  = JCheckBox("Push after commit")
    private val cancelBtn  = JButton("Cancel")
    private val stageButtons = mutableListOf<JButton>()
    /** True while git runs in background: staging and committing are disabled. */
    private var busy = false

    init {
        defaultCloseOperation = DISPOSE_ON_CLOSE
        layout = BorderLayout(8, 8)

        amendCheck.addActionListener { onAmendToggled() }
        pushCheck.addActionListener  { commitBtn.text = if (pushCheck.isSelected) "Commit & Push" else "Commit" }

        add(buildFilesPanel(), BorderLayout.CENTER)
        add(buildSouthPanel(),  BorderLayout.SOUTH)

        refresh()

        pack()
        minimumSize = Dimension(720, 540)
        setLocationRelativeTo(owner)
    }

    private fun buildFilesPanel(): JPanel {
        val panel = JPanel(GridLayout(1, 2, 8, 0))
        panel.border = BorderFactory.createEmptyBorder(8, 8, 0, 8)

        panel.add(filePane("Staged", stagedList, "Unstage selected", "Unstage all") { entries ->
            runGit("Unstage failed") { git.unstagePaths(pathsToUnstage(entries)) }
        })
        panel.add(filePane("Unstaged / Untracked", unstagedList, "Stage selected", "Stage all") { entries ->
            runGit("Stage failed") { git.stagePaths(pathsToStage(entries)) }
        })
        return panel
    }

    private fun filePane(
        title: String, list: JList<String>, btnText: String, allText: String,
        action: (List<String>) -> Unit
    ): JPanel {
        val p = JPanel(BorderLayout(4, 4))
        p.border = BorderFactory.createTitledBorder(title)
        list.selectionMode = ListSelectionModel.MULTIPLE_INTERVAL_SELECTION
        p.add(JScrollPane(list), BorderLayout.CENTER)
        val btn = JButton(btnText).apply { addActionListener { action(list.selectedValuesList) } }
        val allBtn = JButton(allText).apply {
            addActionListener { action((0 until list.model.size).map { list.model.getElementAt(it) }) }
        }
        stageButtons += listOf(btn, allBtn)
        val bar = JPanel(FlowLayout(FlowLayout.LEFT, 4, 4))
        bar.add(btn); bar.add(allBtn)
        p.add(bar, BorderLayout.SOUTH)
        return p
    }

    private fun buildSouthPanel(): JPanel {
        val south = JPanel(BorderLayout(4, 4))
        south.border = BorderFactory.createEmptyBorder(0, 8, 8, 8)

        val msgPanel = JPanel(BorderLayout())
        msgPanel.border = BorderFactory.createTitledBorder("Commit message")
        msgPanel.add(JScrollPane(messageArea), BorderLayout.CENTER)

        val buttons = JPanel(FlowLayout(FlowLayout.RIGHT, 8, 4))
        buttons.add(amendCheck)
        buttons.add(pushCheck)
        cancelBtn.addActionListener { dispose() }
        commitBtn.addActionListener { doCommit() }
        buttons.add(cancelBtn); buttons.add(commitBtn)

        south.add(msgPanel, BorderLayout.CENTER)
        south.add(buttons,  BorderLayout.SOUTH)
        return south
    }

    private fun onAmendToggled() {
        if (!amendCheck.isSelected) return
        val lastMsg = git.lastCommitMessage()
        val current = messageArea.text.trim()
        if (current.isEmpty()) {
            messageArea.text = lastMsg
        } else if (current != lastMsg) {
            val choice = JOptionPane.showConfirmDialog(
                this,
                "Do you want to replace the current commit message with the previous commit message?",
                "Amend",
                JOptionPane.YES_NO_OPTION
            )
            if (choice == JOptionPane.YES_OPTION) messageArea.text = lastMsg
        }
        updateButtons()
    }

    fun refresh() = runGit("Git status failed") { null }

    /** Runs [work] and then `git status` off the EDT, and shows the result. */
    private fun runGit(errorTitle: String, work: () -> Command?) {
        busy = true
        updateButtons()
        object : SwingWorker<Pair<Command?, Command>, Void>() {
            override fun doInBackground() = work() to git.status()
            override fun done() {
                busy = false
                val error = try {
                    val (result, status) = get()
                    showStatus(status)
                    result?.takeIf { !it.success }?.output
                } catch (e: Exception) {
                    e.cause?.message ?: e.toString()
                }
                updateButtons()
                if (error != null && isDisplayable) {
                    JOptionPane.showMessageDialog(this@CommitDialog, error, errorTitle, JOptionPane.ERROR_MESSAGE)
                }
            }
        }.execute()
    }

    private fun updateButtons() {
        stageButtons.forEach { it.isEnabled = !busy }
        listOf(amendCheck, pushCheck, cancelBtn).forEach { it.isEnabled = !busy }
        messageArea.isEditable = !busy
        commitBtn.isEnabled = !busy && (stagedModel.size() > 0 || amendCheck.isSelected)
        cursor = Cursor.getPredefinedCursor(if (busy) Cursor.WAIT_CURSOR else Cursor.DEFAULT_CURSOR)
    }

    private fun showStatus(status: Command) {
        val staged = mutableListOf<String>()
        val unstaged = mutableListOf<String>()

        for (raw in if (status.success) status.output.lines() else emptyList()) {
            if (raw.isBlank() || raw.startsWith("##")) continue
            if (raw.length < 3) continue
            val xy = raw.substring(0, 2)
            val path = raw.substring(3).trim()   // renames: "old -> new"
            val stagedCode   = xy[0]
            val unstagedCode = xy[1]
            if (stagedCode != ' ' && stagedCode != '?') staged.add("$stagedCode $path")
            if (unstagedCode != ' ')                    unstaged.add("$unstagedCode $path")
        }
        stagedList.setEntries(staged)
        unstagedList.setEntries(unstaged)
    }

    private fun doCommit() {
        val msg = messageArea.text.trim()
        if (msg.isBlank() && !amendCheck.isSelected) {
            JOptionPane.showMessageDialog(this, "Commit message is required.", "Commit", JOptionPane.WARNING_MESSAGE)
            return
        }
        val amend = amendCheck.isSelected
        val push  = pushCheck.isSelected
        busy = true
        updateButtons()
        // Commit hooks and push can take minutes: keep them off the EDT.
        object : SwingWorker<Pair<Command, Command?>, Void>() {
            override fun doInBackground(): Pair<Command, Command?> {
                val commit = when {
                    !amend        -> git.commit(msg)
                    msg.isBlank() -> git.commitAmend()
                    else          -> git.commitAmend(msg)
                }
                return commit to (if (commit.success && push) git.push() else null)
            }
            override fun done() {
                busy = false
                updateButtons()
                val (commit, pushed) = try { get() } catch (e: Exception) {
                    showError("Commit", e.cause?.message ?: e.toString())
                    return
                }
                if (!commit.success) {
                    showError("Commit", "Commit failed:\n\n${commit.output}")
                    return
                }
                if (pushed != null && !pushed.success) {
                    showError("Push", "Commit succeeded but push failed:\n\n${pushed.output}")
                }
                onSuccess()
                dispose()
            }
        }.execute()
    }

    /** Also reports when the dialog was closed while git was still running. */
    private fun showError(title: String, message: String) {
        JOptionPane.showMessageDialog(if (isDisplayable) this else owner, message, title, JOptionPane.ERROR_MESSAGE)
    }

    companion object {
        /** Unstaging a rename needs both sides, otherwise half of it stays staged. */
        internal fun pathsToUnstage(entries: List<String>): List<String> =
            entries.flatMap { it.substring(2).split(" -> ") }.distinct()

        /** Only the new side of a rename exists on disk: `git add` of the old one fails the whole batch. */
        internal fun pathsToStage(entries: List<String>): List<String> =
            entries.map { it.substring(2).substringAfter(" -> ") }.distinct()
    }
}
