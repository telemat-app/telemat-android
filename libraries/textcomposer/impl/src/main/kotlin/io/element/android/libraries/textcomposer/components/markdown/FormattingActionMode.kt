/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.textcomposer.components.markdown

import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.widget.EditText

/**
 * Telegram's formatting, in the menu of selected text: the selection is wrapped in the markdown it's sent with, which
 * Telemat for the web writes the same, and the bridges pass on to Telegram, WhatsApp...
 */
internal class FormattingActionMode(private val editText: EditText) : ActionMode.Callback {
    private enum class Format(val label: String, val prefix: String, val suffix: String = prefix) {
        Bold("Bold", "**"),
        Italic("Italic", "_"),
        Underline("Underline", "<u>", "</u>"),
        Strikethrough("Strikethrough", "~~"),
        Monospace("Monospace", "`"),
        Spoiler("Spoiler", "||"),
        Link("Link", "[", "]()"),
    }

    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
        Format.entries.forEachIndexed { index, format ->
            // After the system's own items, so they stay first; the rest go in the overflow, like Telegram's.
            menu.add(Menu.NONE, MENU_ID_BASE + index, MENU_ORDER_BASE + index, format.label)
        }
        return true
    }

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
        val format = Format.entries.getOrNull(item.itemId - MENU_ID_BASE) ?: return false
        val text = editText.text ?: return false
        val start = minOf(editText.selectionStart, editText.selectionEnd)
        val end = maxOf(editText.selectionStart, editText.selectionEnd)
        if (start < 0 || end <= start) return false
        text.insert(end, format.suffix)
        text.insert(start, format.prefix)
        // A link's address goes in the brackets: the cursor waits there.
        val cursor = if (format == Format.Link) end + format.prefix.length + 2 else end + format.prefix.length + format.suffix.length
        editText.setSelection(cursor.coerceAtMost(text.length))
        mode.finish()
        return true
    }

    override fun onDestroyActionMode(mode: ActionMode) = Unit

    private companion object {
        const val MENU_ID_BASE = 0x7E1E_0000
        const val MENU_ORDER_BASE = 100
    }
}
