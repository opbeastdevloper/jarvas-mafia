package com.example

import com.example.core.DocumentType
import com.example.core.JarvisEngine
import com.example.core.MemoryCategory
import com.example.core.PreferredLanguage
import com.example.core.TaskStatus
import com.example.core.ThemeMode
import com.example.engines.CommandClassification
import com.example.engines.SecurityEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisEngineTest {

    private val securityEngine = SecurityEngine()

    @Test
    fun `blocks destructive shell and windows-only commands`() {
        val rmResult = securityEngine.classifyInput("rm -rf /tmp/files", requireConfirmCommands = true)
        assertTrue(rmResult is CommandClassification.UnsupportedPlatformAction)

        val psResult = securityEngine.classifyInput("run powershell script", requireConfirmCommands = false)
        assertTrue(psResult is CommandClassification.UnsupportedPlatformAction)

        val mouseResult = securityEngine.classifyInput("click mouse at 200,300", requireConfirmCommands = false)
        assertTrue(mouseResult is CommandClassification.UnsupportedPlatformAction)
    }

    @Test
    fun `requires confirmation before sending emails or deleting data`() {
        val emailResult = securityEngine.classifyInput("send email to ali@example.com about launch", requireConfirmCommands = false)
        assertTrue(emailResult is CommandClassification.RequiresConfirmation)
        assertEquals("SEND_MESSAGE_DRAFT", (emailResult as CommandClassification.RequiresConfirmation).request.actionType)

        val deleteResult = securityEngine.classifyInput("delete my old notes", requireConfirmCommands = false)
        assertTrue(deleteResult is CommandClassification.RequiresConfirmation)
        assertEquals("DELETE_CONFIRM_NOTICE", (deleteResult as CommandClassification.RequiresConfirmation).request.actionType)
    }

    @Test
    fun `routes volume commands accurately`() {
        val setVol = securityEngine.classifyInput("set volume to 65%", requireConfirmCommands = true)
        assertEquals(CommandClassification.SafeVolume(targetPercent = 65, raise = null), setVol)

        val mute = securityEngine.classifyInput("mute volume", requireConfirmCommands = true)
        assertEquals(CommandClassification.SafeVolume(targetPercent = 0, raise = null), mute)

        val up = securityEngine.classifyInput("volume up please", requireConfirmCommands = true)
        assertEquals(CommandClassification.SafeVolume(targetPercent = null, raise = true), up)
    }

    @Test
    fun `routes summarize url and gated app launches`() {
        val summarize = securityEngine.classifyInput("summarize https://developer.android.com/compose", requireConfirmCommands = true)
        assertTrue(summarize is CommandClassification.SummarizeUrl)
        assertEquals("https://developer.android.com/compose", (summarize as CommandClassification.SummarizeUrl).url)

        val gatedOpen = securityEngine.classifyInput("open calculator", requireConfirmCommands = true)
        assertTrue(gatedOpen is CommandClassification.RequiresConfirmation)
        assertEquals(JarvisEngine.AUTOMATION, (gatedOpen as CommandClassification.RequiresConfirmation).request.engine)

        val directOpen = securityEngine.classifyInput("open calculator", requireConfirmCommands = false)
        assertEquals(CommandClassification.OpenApp("calculator"), directOpen)
    }

    @Test
    fun `routes multilingual general questions to AI engine`() {
        val hindi = securityEngine.classifyInput("कोरूटीन्स को आसान हिंदी में समझाएं", requireConfirmCommands = true)
        assertEquals(CommandClassification.GeneralAiQuery, hindi)

        val urdu = securityEngine.classifyInput("مجھے کوٹلن فلو کی مثال دیں", requireConfirmCommands = true)
        assertEquals(CommandClassification.GeneralAiQuery, urdu)
    }

    @Test
    fun `enum deserialization falls back safely on unknown values`() {
        assertEquals(PreferredLanguage.AUTO, PreferredLanguage.fromRaw("UNKNOWN_LANG"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromRaw(null))
        assertEquals(TaskStatus.PENDING, TaskStatus.fromRaw("BOGUS"))
        assertEquals(MemoryCategory.PREFERENCE, MemoryCategory.fromRaw("OLD"))
        assertEquals(DocumentType.NOTE, DocumentType.fromRaw("INVALID"))
        assertEquals(JarvisEngine.AI, JarvisEngine.fromRaw("LEGACY"))
    }
}
