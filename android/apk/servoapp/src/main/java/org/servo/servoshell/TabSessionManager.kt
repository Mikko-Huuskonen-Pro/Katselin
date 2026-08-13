package org.servo.servoshell

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Persists open browser tabs (URL, title, order, active index) across app restarts.
 */
class TabSessionManager(context: Context) {
    private val sessionFile = File(context.filesDir, SESSION_FILE)

    fun saveSession(tabs: List<SavedTab>, activeIndex: Int) {
        if (tabs.isEmpty()) {
            clearSession()
            return
        }

        try {
            val root = JSONObject()
            root.put("version", SESSION_VERSION)
            root.put("activeIndex", activeIndex.coerceIn(0, tabs.lastIndex))

            val tabsArray = JSONArray()
            for (tab in tabs) {
                tabsArray.put(
                    JSONObject().apply {
                        put("url", tab.url)
                        put("title", tab.title)
                    },
                )
            }
            root.put("tabs", tabsArray)

            sessionFile.writeText(root.toString(2))
            Log.d(TAG, "Session saved (${tabs.size} tabs, active=$activeIndex)")
        } catch (e: JSONException) {
            Log.e(TAG, "Error saving session", e)
        } catch (e: IOException) {
            Log.e(TAG, "Error saving session", e)
        }
    }

    fun loadSession(): TabSession? {
        if (!sessionFile.exists()) {
            return null
        }

        return try {
            val root = JSONObject(sessionFile.readText())
            if (root.optInt("version", 0) != SESSION_VERSION) {
                Log.w(TAG, "Unsupported session version, ignoring")
                return null
            }

            val tabsArray = root.getJSONArray("tabs")
            val tabs = buildList {
                for (i in 0 until tabsArray.length()) {
                    val obj = tabsArray.getJSONObject(i)
                    val url = obj.optString("url")
                    if (url.isBlank()) {
                        continue
                    }
                    add(
                        SavedTab(
                            url = url,
                            title = obj.optString("title"),
                        ),
                    )
                }
            }

            if (tabs.isEmpty()) {
                null
            } else {
                TabSession(
                    tabs = tabs,
                    activeIndex = root.optInt("activeIndex", 0).coerceIn(0, tabs.lastIndex),
                )
            }
        } catch (e: JSONException) {
            Log.e(TAG, "Error loading session", e)
            null
        } catch (e: IOException) {
            Log.e(TAG, "Error loading session", e)
            null
        }
    }

    fun clearSession() {
        if (sessionFile.exists()) {
            sessionFile.delete()
        }
    }

    data class SavedTab(
        val url: String,
        val title: String,
    )

    data class TabSession(
        val tabs: List<SavedTab>,
        val activeIndex: Int,
    ) {
        /**
         * KOTISATAMA-PATCH: rajaa istunto live-webview-kattoon (vaihe 3 discard ei ole buildissa) —
         * 将会话裁到live webview上限（阶段3 discard未进构建）。
         *
         * Säilyttää aktiivisen välilehden ikkunassa. Vanhemmat tabs.json-istunnot (>5)
         * eivät enää yritä materialisoida kaikkia webviewejä kerralla.
         */
        fun cappedTo(maxLiveWebviews: Int): TabSession {
            if (maxLiveWebviews < 1 || tabs.size <= maxLiveWebviews) {
                return this
            }
            val active = activeIndex.coerceIn(0, tabs.lastIndex)
            val start = (active - (maxLiveWebviews - 1))
                .coerceAtLeast(0)
                .coerceAtMost(tabs.size - maxLiveWebviews)
            val sliced = tabs.subList(start, start + maxLiveWebviews)
            return TabSession(
                tabs = sliced.toList(),
                activeIndex = (active - start).coerceIn(0, sliced.lastIndex),
            )
        }
    }

    companion object {
        private const val TAG = "TabSessionManager"
        private const val SESSION_FILE = "tabs.json"
        private const val SESSION_VERSION = 1
    }
}
