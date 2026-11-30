package com.suzy.ai.data

import android.content.Context
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DataBackupManager {

    /**
     * Builds a secret-free JSON backup of non-sensitive user preferences, memories, tasks, notes, and finance entries.
     * Strictly excludes API keys, PINs, passphrases, and stealth codewords.
     */
    fun buildSecretFreeBackupJson(
        settings: SuzySettings,
        memories: List<MemoryItem>,
        tasks: List<PlannerTaskItem>,
        notes: List<NoteVaultItem>,
        finance: List<FinanceEntryItem>
    ): String {
        val root = JSONObject()
        root.put("app", "Suzy AI")
        root.put("packageId", "com.suzy.ai")
        root.put("exportedAt", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
        root.put("secretsExcluded", true)

        root.put("preferences", JSONObject().apply {
            put("activePersonaName", settings.activePersonaName)
            put("voiceName", settings.voiceName)
            put("chatProvider", settings.chatProvider)
            put("chatModelId", settings.chatModelId)
            put("liveModelId", settings.modelId)
            put("orbStyle", settings.orbStyle)
            put("uiThemeSkin", settings.uiThemeSkin)
            put("conversationLanguage", settings.conversationLanguage)
            put("ownerName", settings.ownerName)
            put("ownerNickname", settings.ownerNickname)
        })

        root.put("memories", JSONArray().apply {
            memories.forEach { m ->
                put(JSONObject().apply {
                    put("category", m.category)
                    put("content", m.content)
                    put("pinned", m.pinned)
                    put("createdAt", m.createdAt)
                })
            }
        })

        root.put("tasks", JSONArray().apply {
            tasks.forEach { t ->
                put(JSONObject().apply {
                    put("title", t.title)
                    put("category", t.category)
                    put("completed", t.completed)
                })
            }
        })

        root.put("notes", JSONArray().apply {
            notes.forEach { n ->
                put(JSONObject().apply {
                    put("kind", n.kind)
                    put("title", n.title)
                    put("body", n.body)
                    put("checked", n.checked)
                })
            }
        })

        root.put("finance", JSONArray().apply {
            finance.forEach { f ->
                put(JSONObject().apply {
                    put("kind", f.kind)
                    put("title", f.title)
                    put("amountInr", f.amountInr)
                    put("settled", f.settled)
                })
            }
        })

        return root.toString(2)
    }

    fun saveBackupToAppStorage(context: Context, jsonContent: String): Result<File> {
        return try {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
            if (!dir.exists()) dir.mkdirs()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(dir, "suzy_backup_$stamp.json")
            outFile.writeText(jsonContent, Charsets.UTF_8)
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
