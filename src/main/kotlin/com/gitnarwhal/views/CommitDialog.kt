package com.gitnarwhal.views

import com.gitnarwhal.backend.Git
import java.awt.BorderLayout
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

        panel.add(filePane("Staged", stagedList, "Unstage selected") {
            stagedList.selectedValuesList.forEach { git.unstage(it.substring(2)) }
            refresh()
        })
        panel.add(filePane("Unstaged / Untracked", unstagedList, "Stage selected") {
            unstagedList.selectedValuesList.forEach { git.add(it.substring(2)) }
            refresh()
        })
        return panel
    }

    private fun filePane(title: String, list: JList<String>, btnText: String, action: () -> Unit): JPanel {
        val p = JPanel(BorderLayout(4, 4))
        p.border = BorderFactory.createTitledBorder(title)
        list.selectionMode = ListSelectionModel.MULTIPLE_INTERVAL_SELECTION
        p.add(JScrollPane(list), BorderLayout.CENTER)
        val btn = JButton(btnText).apply { addActionListener { action() } }
        val stageAllBtn = JButton(if (title.startsWith("Staged")) "Unstage all" else "Stage all").apply {
            addActionListener {
                val model = list.model as DefaultListModel<String>
                (0 until model.size).forEach { i ->
                    val path = model.get(i).substring(2)
                    if (title.startsWith("Staged")) git.unstage(path) else git.add(path)
                }
                refresh()
            }
        }
        val bar = JPanel(FlowLayout(FlowLayout.LEFT, 4, 4))
        bar.add(btn); bar.add(stageAllBtn)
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
        val cancel = JButton("Cancel").apply { addActionListener { dispose() } }
        commitBtn.addActionListener { doCommit() }
        buttons.add(cancel); buttons.add(commitBtn)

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
        refresh()
    }

    fun refresh() {
        val status = git.status()
        val staged = mutableListOf<String>()
        val unstaged = mutableListOf<String>()
        if (!status.success) {
            stagedList.setEntries(staged)
            unstagedList.setEntries(unstaged)
            return
        }

        for (raw in status.output.lines()) {
            if (raw.isBlank() || raw.startsWith("##")) continue
            if (raw.length < 3) continue
            val xy = raw.substring(0, 2)
            val path = raw.substring(3).substringBefore(" -> ").trim()
            val stagedCode   = xy[0]
            val unstagedCode = xy[1]
            if (stagedCode != ' ' && stagedCode != '?') staged.add("$stagedCode $path")
            if (unstagedCode != ' ')                    unstaged.add("$unstagedCode $path")
        }
        stagedList.setEntries(staged)
        unstagedList.setEntries(unstaged)
        commitBtn.isEnabled = stagedModel.size() > 0 || amendCheck.isSelected
    }

    private fun doCommit() {
        val msg = messageArea.text.trim()
        if (msg.isBlank() && !amendCheck.isSelected) {
            JOptionPane.showMessageDialog(this, "Commit message is required.", "Commit", JOptionPane.WARNING_MESSAGE)
            return
        }
        val result = if (amendCheck.isSelected) {
            if (msg.isBlank()) git.commitAmend() else git.commitAmend(msg)
        } else {
            git.commit(msg)
        }
        if (result.success) {
            if (pushCheck.isSelected) {
                val pushResult = git.push()
                if (!pushResult.success) {
                    JOptionPane.showMessageDialog(this, "Commit succeeded but push failed:\n\n${pushResult.output}", "Push", JOptionPane.ERROR_MESSAGE)
                }
            }
            onSuccess()
            dispose()
        } else {
            JOptionPane.showMessageDialog(this, "Commit failed:\n\n${result.output}", "Commit", JOptionPane.ERROR_MESSAGE)
        }
    }
}
