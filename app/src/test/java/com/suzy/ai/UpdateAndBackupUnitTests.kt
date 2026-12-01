package com.suzy.ai

import com.suzy.ai.data.DataBackupManager
import com.suzy.ai.data.FinanceEntryItem
import com.suzy.ai.data.MemoryItem
import com.suzy.ai.data.NoteVaultItem
import com.suzy.ai.data.PlannerTaskItem
import com.suzy.ai.data.SuzySettings
import com.suzy.ai.update.GitHubReleaseGate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateAndBackupUnitTests {

    @Test
    fun testIsNewerVersionUpgradesEqualAndDowngrades() {
        // Upgrades
        assertTrue(GitHubReleaseGate.isNewerVersion("v1.0.82", "1.0.81"))
        assertTrue(GitHubReleaseGate.isNewerVersion("V2.0.0", "1.9.99"))
        assertTrue(GitHubReleaseGate.isNewerVersion("1.0.10", "1.0.9"))

        // Equal versions
        assertFalse(GitHubReleaseGate.isNewerVersion("v1.0.81", "1.0.81"))
        assertFalse(GitHubReleaseGate.isNewerVersion("1.0.81", "v1.0.81"))
        assertFalse(GitHubReleaseGate.isNewerVersion("v1.2.0", "1.2"))

        // Downgrades
        assertFalse(GitHubReleaseGate.isNewerVersion("v1.0.80", "1.0.81"))
        assertFalse(GitHubReleaseGate.isNewerVersion("1.0.9", "1.0.10"))
        assertFalse(GitHubReleaseGate.isNewerVersion("v0.9.99", "1.0.0"))
    }

    @Test
    fun testIsNewerVersionPreReleaseSegmentCountsAndBlankInputs() {
        // Pre-release suffixes
        assertTrue(GitHubReleaseGate.isNewerVersion("v2.0.0-rc1", "1.0.99"))
        assertFalse(GitHubReleaseGate.isNewerVersion("v1.0.81-beta", "1.0.81"))
        assertTrue(GitHubReleaseGate.isNewerVersion("v1.0.82-alpha.1", "1.0.81-rc1"))

        // Different segment counts
        assertTrue(GitHubReleaseGate.isNewerVersion("v1.1", "1.0.99"))
        assertTrue(GitHubReleaseGate.isNewerVersion("v1.0.1", "1.0"))
        assertFalse(GitHubReleaseGate.isNewerVersion("v1.0", "1.0.1"))

        // Blank / non-numeric inputs
        assertFalse(GitHubReleaseGate.isNewerVersion("", "1.0.81"))
        assertFalse(GitHubReleaseGate.isNewerVersion("   ", "1.0.81"))
        assertFalse(GitHubReleaseGate.isNewerVersion("v", "1.0.81"))
        assertFalse(GitHubReleaseGate.isNewerVersion("v-rc1", "1.0.81"))
        assertTrue(GitHubReleaseGate.isNewerVersion("v1.0.0", ""))
    }

    @Test
    fun testBackupRoundTripPreservesDataAndExcludesSecrets() {
        val settings = SuzySettings(
            apiKey = "AIzaSySecretGeminiKey001",
            backupApiKey = "AIzaSyBackupGeminiKey002",
            groqApiKey = "gsk_SecretGroqKey003",
            openRouterApiKey = "sk-or-SecretOpenRouter004",
            customChatApiKey = "custom-SecretChatKey005",
            webSearchApiKey = "tavily-SecretSearchKey006",
            ownerPin = "8472",
            ownerPassphrase = "omega-vault-passphrase",
            stealthCodeword = "shadow-protocol",
            activePersonaName = "Aanya",
            modelId = "models/gemini-3.8-live-extended-thinking"
        )
        val memories = listOf(
            MemoryItem(
                id = "m1",
                category = "Preferences",
                content = "Prefers black coffee in the morning",
                createdAt = "2026-12-01",
                pinned = true
            ),
            MemoryItem(
                id = "m2",
                category = "Work",
                content = "Android release checklist",
                createdAt = "2026-12-01",
                pinned = false
            )
        )
        val tasks = listOf(
            PlannerTaskItem(
                id = "t1",
                title = "Review release build",
                category = "Work",
                timeLabel = "10:00 AM",
                completed = false
            ),
            PlannerTaskItem(
                id = "t2",
                title = "Call mom",
                category = "Personal",
                timeLabel = "07:00 PM",
                completed = true
            )
        )
        val notes = listOf(
            NoteVaultItem(
                id = "n1",
                kind = "MEMO",
                title = "Architecture Idea",
                body = "Keep protocol pure Kotlin",
                timestamp = "2026-12-01",
                checked = false
            ),
            NoteVaultItem(
                id = "n2",
                kind = "SHOPPING",
                title = "Desk Cable",
                body = "USB-C braided 2m",
                timestamp = "2026-12-01",
                checked = true
            )
        )
        val finance = listOf(
            FinanceEntryItem(
                id = "f1",
                kind = "EXPENSE",
                title = "Metro Recharge",
                personOrCategory = "Travel",
                amountInr = 250.50,
                dueDateOrNote = "Monthly pass",
                settled = true
            ),
            FinanceEntryItem(
                id = "f2",
                kind = "UDHAAR_LENA",
                title = "Dinner Split",
                personOrCategory = "Rohan",
                amountInr = 640.0,
                dueDateOrNote = "Friday",
                settled = false
            )
        )

        val json = DataBackupManager.buildSecretFreeBackupJson(
            settings = settings,
            memories = memories,
            tasks = tasks,
            notes = notes,
            finance = finance
        )

        // Secrets must never be serialized into backup JSON
        assertFalse(json.contains("AIzaSySecretGeminiKey001"))
        assertFalse(json.contains("AIzaSyBackupGeminiKey002"))
        assertFalse(json.contains("gsk_SecretGroqKey003"))
        assertFalse(json.contains("sk-or-SecretOpenRouter004"))
        assertFalse(json.contains("custom-SecretChatKey005"))
        assertFalse(json.contains("tavily-SecretSearchKey006"))
        assertFalse(json.contains("8472"))
        assertFalse(json.contains("omega-vault-passphrase"))
        assertFalse(json.contains("shadow-protocol"))

        val root = JSONObject(json)
        assertTrue(root.getBoolean("secretsExcluded"))
        val prefs = root.getJSONObject("preferences")
        assertFalse(prefs.has("apiKey"))
        assertFalse(prefs.has("backupApiKey"))
        assertFalse(prefs.has("groqApiKey"))
        assertFalse(prefs.has("openRouterApiKey"))
        assertFalse(prefs.has("customChatApiKey"))
        assertFalse(prefs.has("webSearchApiKey"))
        assertFalse(prefs.has("ownerPin"))
        assertFalse(prefs.has("ownerPassphrase"))
        assertFalse(prefs.has("stealthCodeword"))

        val parsedResult = DataBackupManager.parseBackupJson(json)
        assertTrue(parsedResult.isSuccess)
        val parsed = parsedResult.getOrThrow()

        assertEquals(
            listOf(
                "Preferences" to "Prefers black coffee in the morning",
                "Work" to "Android release checklist"
            ),
            parsed.memories
        )
        assertEquals(listOf("Review release build", "Call mom"), parsed.tasks)
        assertEquals(
            listOf(
                Triple("MEMO", "Architecture Idea", "Keep protocol pure Kotlin"),
                Triple("SHOPPING", "Desk Cable", "USB-C braided 2m")
            ),
            parsed.notes
        )

        assertEquals(2, parsed.finance.size)
        assertEquals("EXPENSE", parsed.finance[0].kind)
        assertEquals("Metro Recharge", parsed.finance[0].title)
        assertEquals(250.50, parsed.finance[0].amountInr, 0.001)
        assertTrue(parsed.finance[0].settled)
        assertTrue(parsed.finance[0].id.isNotBlank())

        assertEquals("UDHAAR_LENA", parsed.finance[1].kind)
        assertEquals("Dinner Split", parsed.finance[1].title)
        assertEquals(640.0, parsed.finance[1].amountInr, 0.001)
        assertFalse(parsed.finance[1].settled)
        assertTrue(parsed.finance[1].id.isNotBlank())

        assertEquals("Aanya", parsed.preferredPersona)
        assertEquals("models/gemini-3.8-live-extended-thinking", parsed.preferredLiveModel)
    }

    @Test
    fun testParseBackupJsonHandlesBlankPreferencesAndInvalidJson() {
        val blankPrefJson = DataBackupManager.buildSecretFreeBackupJson(
            settings = SuzySettings(activePersonaName = " ", modelId = ""),
            memories = emptyList(),
            tasks = emptyList(),
            notes = emptyList(),
            finance = emptyList()
        )
        val parsed = DataBackupManager.parseBackupJson(blankPrefJson).getOrThrow()
        assertNull(parsed.preferredPersona)
        assertNull(parsed.preferredLiveModel)

        assertTrue(DataBackupManager.parseBackupJson("not-valid-json").isFailure)
    }
}
