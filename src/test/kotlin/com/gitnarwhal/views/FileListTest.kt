package com.gitnarwhal.views

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.Component
import javax.swing.DefaultListModel
import javax.swing.JList

class FileListTest {

    @Test
    fun `filling a big list renders a constant number of cells`() {
        var renders = 0
        val list = JList(DefaultListModel<String>())
        val delegate = FileStatusCellRenderer()
        list.setCellRenderer { l, value, index, selected, focus ->
            renders++
            delegate.getListCellRendererComponent(l, value, index, selected, focus) as Component
        }

        list.setEntries((1..3000).map { "A dir/file$it.lua" })

        assertEquals(3000, list.model.size)
        assertTrue(renders < 10, "rendered $renders cells")
    }

    @Test
    fun `new entries replace the old ones and the widest one sizes the cells`() {
        val list = JList(DefaultListModel<String>())
        list.cellRenderer = FileStatusCellRenderer()
        list.setEntries(listOf("M a"))
        val narrow = list.fixedCellWidth

        list.setEntries(listOf("M b", "M a/much/longer/path/to/some/file.txt"))

        assertEquals(2, list.model.size)
        assertTrue(list.fixedCellWidth > narrow)

        list.setEntries(emptyList())
        assertEquals(0, list.model.size)
    }
}
