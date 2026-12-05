package org.orderarchive.pilot

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.content.ContextCompat
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

class ArchiveRuntime(val appContext: Context) {
    val store: ArchiveStore = ArchiveStore(appContext).apply {
        setWriteAheadLoggingEnabled(true)
    }
    val importer: ImportQueue = ImportQueue(appContext, store)
    val exports: PreparedExport = PreparedExport(
        dir = File(appContext.filesDir, "exports"),
        resolver = appContext.contentResolver,
        context = appContext
    )

    private val workspace: SharedPreferences =
        appContext.getSharedPreferences("workspace", Context.MODE_PRIVATE)

    fun state(): JSONObject = runCatching {
        val raw = workspace.getString(KEY_STATE, "{}") ?: "{}"
        JSONObject(raw)
    }.getOrElse { JSONObject() }

    fun saveState(obj: JSONObject) {
        workspace.edit().putString(KEY_STATE, obj.toString()).apply()
    }

    fun searchHistory(): List<RecentSearch> = runCatching {
        val raw = workspace.getString(KEY_RECENT_SEARCHES, "[]") ?: "[]"
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val mode = runCatching { SearchMode.valueOf(item.getString("mode")) }.getOrNull()
                    ?: continue
                val query = item.optString("query", "")
                if (query.isNotBlank()) {
                    add(RecentSearch(mode = mode, query = query))
                }
            }
        }
    }.getOrElse { emptyList() }

    fun saveSearchHistory(list: List<RecentSearch>) {
        val array = JSONArray()
        for (item in list) {
            array.put(
                JSONObject()
                    .put("mode", item.mode.name)
                    .put("query", item.query)
            )
        }
        workspace.edit().putString(KEY_RECENT_SEARCHES, array.toString()).apply()
    }

    fun verifierProfile(): VerifierProfile = runCatching {
        val raw = workspace.getString(KEY_VERIFIER_PROFILE, null) ?: return VerifierProfile()
        VerifierProfile.fromJson(JSONObject(raw))
    }.getOrElse { VerifierProfile() }

    fun saveVerifierProfile(profile: VerifierProfile) {
        workspace.edit().putString(KEY_VERIFIER_PROFILE, profile.json().toString()).apply()
    }

    fun keepImportRunning() {
        try {
            ContextCompat.startForegroundService(
                appContext,
                Intent(appContext, ImportService::class.java)
            )
        } catch (_: IllegalStateException) {
        } catch (_: SecurityException) {
        }
    }

    companion object {
        private const val KEY_STATE = "current"
        private const val KEY_RECENT_SEARCHES = "recentSearches"
        private const val KEY_VERIFIER_PROFILE = "verifierProfile"
    }
}
