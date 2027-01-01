package com.gitnarwhal.views

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CommitDialogPathsTest {

    private val entries = listOf("R old.txt -> new.txt", "M [PMM]/a.lua")

    @Test
    fun `unstaging a rename covers both sides`() {
        assertEquals(listOf("old.txt", "new.txt", "[PMM]/a.lua"), CommitDialog.pathsToUnstage(entries))
    }

    @Test
    fun `staging a rename only adds the file that exists`() {
        assertEquals(listOf("new.txt", "[PMM]/a.lua"), CommitDialog.pathsToStage(entries))
    }
}
