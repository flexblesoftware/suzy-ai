package com.suzy.ai.data

import android.content.Context
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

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
            put("voiceStyle", settings.voiceStyle)
            put("conversationStyle", settings.conversationStyle)
            put("speakingSpeed", settings.speakingSpeed.toDouble())
            put("expressiveness", settings.expressiveness.toDouble())
            put("playfulness", settings.playfulness.toDouble())
            put("humorLevel", settings.humorLevel.toDouble())
            put("affectionLevel", settings.affectionLevel.toDouble())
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


    data class ParsedBackupData(
        val memories: List<Pair<String, String>>,
        val tasks: List<String>,
        val notes: List<Triple<String, String, String>>,
        val finance: List<FinanceEntryItem> = emptyList(),
        val preferredPersona: String? = null,
        val preferredLiveModel: String? = null
    )

    fun parseBackupJson(rawJson: String): Result<ParsedBackupData> {
        return try {
            val root = JSONObject(rawJson.trim())
            val memList = mutableListOf<Pair<String, String>>()
            val memArr = root.optJSONArray("memories")
            if (memArr != null) {
                for (i in 0 until memArr.length()) {
                    val o = memArr.optJSONObject(i) ?: continue
                    val cat = o.optString("category", "Personal")
                    val content = o.optString("content").trim()
                    if (content.isNotBlank()) memList.add(cat to content)
                }
            }
            val taskList = mutableListOf<String>()
            val taskArr = root.optJSONArray("tasks")
            if (taskArr != null) {
                for (i in 0 until taskArr.length()) {
                    val o = taskArr.optJSONObject(i) ?: continue
                    val t = o.optString("title").trim()
                    if (t.isNotBlank()) taskList.add(t)
                }
            }
            val noteList = mutableListOf<Triple<String, String, String>>()
            val noteArr = root.optJSONArray("notes")
            if (noteArr != null) {
                for (i in 0 until noteArr.length()) {
                    val o = noteArr.optJSONObject(i) ?: continue
                    val k = o.optString("kind", "MEMO")
                    val t = o.optString("title").trim()
                    val b = o.optString("body").trim()
                    if (t.isNotBlank()) noteList.add(Triple(k, t, b))
                }
            }
            val financeList = mutableListOf<FinanceEntryItem>()
            val finArr = root.optJSONArray("finance")
            if (finArr != null) {
                for (i in 0 until finArr.length()) {
                    val o = finArr.optJSONObject(i) ?: continue
                    val kind = o.optString("kind", "EXPENSE").trim().ifBlank { "EXPENSE" }
                    val title = o.optString("title").trim()
                    val amount = o.optDouble("amountInr", 0.0)
                    val settled = o.optBoolean("settled", false)
                    if (title.isNotBlank() && !amount.isNaN() && !amount.isInfinite()) {
                        financeList.add(
                            FinanceEntryItem(
                                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                                kind = kind,
                                title = title,
                                personOrCategory = o.optString("personOrCategory", "General"),
                                amountInr = amount,
                                dueDateOrNote = o.optString("dueDateOrNote", ""),
                                settled = settled
                            )
                        )
                    }
                }
            }
            val prefs = root.optJSONObject("preferences")
            val preferredPersona = prefs?.takeIf { !it.isNull("activePersonaName") }
                ?.optString("activePersonaName")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            val preferredLiveModel = prefs?.takeIf { !it.isNull("liveModelId") }
                ?.optString("liveModelId")
                ?.trim()
                ?.takeIf { it.isNotBlank() }

            Result.success(
                ParsedBackupData(
                    memories = memList,
                    tasks = taskList,
                    notes = noteList,
                    finance = financeList,
                    preferredPersona = preferredPersona,
                    preferredLiveModel = preferredLiveModel
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
