/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.accounts

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.core.content.getSystemService
import androidx.core.net.toUri

/**
 * What makes signing in easy when the messenger's own app is on the same phone, as it mostly is: opening it, and
 * carrying the code between the two.
 */
internal object SamePhone {
    private val PACKAGES = mapOf(
        "telegram" to listOf("org.telegram.messenger", "org.telegram.messenger.web"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
    )

    private val TELEGRAM_CODE = Regex("(?<!\\d)\\d{5,6}(?!\\d)")

    // The chat Telegram sends its codes in.
    private const val TELEGRAM_CODES = "tg://openmessage?user_id=777000"

    /** Opens the messenger, Telegram at the chat with its codes; null when it isn't on this phone. */
    fun appOf(context: Context, network: String): Intent? = PACKAGES[network].orEmpty().firstNotNullOfOrNull { app ->
        context.packageManager.getLaunchIntentForPackage(app)?.let { start ->
            val toCodes = Intent(Intent.ACTION_VIEW, TELEGRAM_CODES.toUri()).setPackage(app)
            if (network == "telegram" && toCodes.resolveActivity(context.packageManager) != null) toCodes else start
        }
    }

    fun copyCode(context: Context, code: String) {
        val clip = ClipData.newPlainText("Code", code)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        }
        context.getSystemService<ClipboardManager>()?.setPrimaryClip(clip)
    }

    /** The code the user has copied in Telegram, or the message that has it. */
    fun copiedTelegramCode(context: Context): String? {
        val clip = context.getSystemService<ClipboardManager>()?.primaryClip ?: return null
        return (0 until clip.itemCount).firstNotNullOfOrNull { telegramCodeIn(clip.getItemAt(it).coerceToText(context)) }
    }

    /** One code and no more: of a text with several numbers, like a phone's in groups, none is meant for sure. */
    internal fun telegramCodeIn(text: CharSequence): String? = TELEGRAM_CODE.findAll(text).map { it.value }.distinct().singleOrNull()
}
