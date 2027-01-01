package com.gitnarwhal.views

import javax.swing.DefaultListModel
import javax.swing.JList

/**
 * Replaces the content of a file list in one go.
 *
 * Without fixed cell sizes a JList re-measures every row on every model event, so
 * adding N files one by one renders N²/2 cells on the EDT and freezes the app on
 * big commits. Here the size comes from the widest entry only, and the model fires
 * a single event.
 */
internal fun JList<String>.setEntries(entries: List<String>) {
    val model = model as DefaultListModel<String>
    model.clear()
    if (entries.isEmpty()) return
    val metrics = getFontMetrics(font)
    // Trailing spaces leave room for the bold status letter added by the renderer.
    prototypeCellValue = entries.maxBy { metrics.stringWidth(it) } + "    "
    model.addAll(entries)
}
