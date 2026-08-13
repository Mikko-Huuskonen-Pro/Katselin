/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.servo.servoshell

import android.app.AlertDialog
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.servo.servoview.ServoView

// KOTISATAMA-PATCH: Android <select> — portattu Avomerista 2026-08-12 (PLAT-1)
internal object PlatformDialogs {
    private data class SelectRow(
        val id: Int,
        val label: String,
        val enabled: Boolean,
        val isHeader: Boolean,
    )

    fun showSelectElement(context: Context, servoView: ServoView, json: String) {
        val payload = runCatching { JSONObject(json) }.getOrNull() ?: run {
            servoView.dismissSelectElement()
            return
        }
        val allowMultiple = payload.optBoolean("allowMultiple", false)
        val selected = payload.optJSONArray("selected") ?: JSONArray()
        val selectedIds = buildSet {
            for (i in 0 until selected.length()) {
                add(selected.optInt(i))
            }
        }.toMutableSet()
        val rows = flattenSelectRows(payload.optJSONArray("options") ?: JSONArray())
        val selectableRows = rows.filter { !it.isHeader && it.enabled }
        if (selectableRows.isEmpty()) {
            servoView.dismissSelectElement()
            return
        }

        val labels = rows.map { row ->
            when {
                row.isHeader -> row.label.uppercase()
                !row.enabled -> "${row.label} ✗"
                else -> row.label
            }
        }.toTypedArray()

        val checkedItems = BooleanArray(rows.size) { index ->
            val row = rows[index]
            !row.isHeader && selectedIds.contains(row.id)
        }

        val dialogBuilder = AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.select_title))
            .setOnCancelListener { servoView.dismissSelectElement() }

        if (allowMultiple) {
            dialogBuilder
                .setMultiChoiceItems(labels, checkedItems) { _, which, isChecked ->
                    val row = rows[which]
                    if (!row.isHeader && row.enabled) {
                        if (isChecked) {
                            selectedIds.add(row.id)
                        } else {
                            selectedIds.remove(row.id)
                        }
                    }
                }
                .setPositiveButton(context.getString(R.string.ok)) { _, _ ->
                    servoView.submitSelectElement(selectedIds.toIntArray())
                }
                .setNegativeButton(context.getString(R.string.cancel)) { _, _ ->
                    servoView.dismissSelectElement()
                }
        } else {
            dialogBuilder.setItems(labels) { dialog, which ->
                val row = rows[which]
                if (row.isHeader || !row.enabled) {
                    return@setItems
                }
                servoView.submitSelectElement(intArrayOf(row.id))
                dialog.dismiss()
            }
        }

        dialogBuilder.show()
    }

    private fun flattenSelectRows(options: JSONArray): List<SelectRow> {
        val rows = mutableListOf<SelectRow>()
        for (i in 0 until options.length()) {
            val entry = options.optJSONObject(i) ?: continue
            when (entry.optString("type")) {
                "option" -> {
                    rows.add(
                        SelectRow(
                            id = entry.optInt("id"),
                            label = entry.optString("label"),
                            enabled = !entry.optBoolean("disabled"),
                            isHeader = false,
                        ),
                    )
                }
                "optgroup" -> {
                    rows.add(
                        SelectRow(
                            id = -1,
                            label = entry.optString("label"),
                            enabled = false,
                            isHeader = true,
                        ),
                    )
                    val groupOptions = entry.optJSONArray("options") ?: JSONArray()
                    for (j in 0 until groupOptions.length()) {
                        val option = groupOptions.optJSONObject(j) ?: continue
                        rows.add(
                            SelectRow(
                                id = option.optInt("id"),
                                label = "  ${option.optString("label")}",
                                enabled = !option.optBoolean("disabled"),
                                isHeader = false,
                            ),
                        )
                    }
                }
            }
        }
        return rows
    }

    private fun Set<Int>.toIntArray(): IntArray = map { it.toInt() }.toIntArray()
}
