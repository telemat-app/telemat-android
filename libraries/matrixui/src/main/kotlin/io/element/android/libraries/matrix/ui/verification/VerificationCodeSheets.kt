/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.verification

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.designsystem.theme.components.TextFieldValidity
import io.element.android.libraries.matrix.api.verification.VerificationCode
import io.element.android.libraries.matrix.api.verification.VerificationCodes
import io.element.android.libraries.matrix.api.verification.WrongVerificationCodeException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

private val CHECK_INTERVAL = 3.seconds

private sealed interface Shown {
    data object Loading : Shown
    data class Code(val code: VerificationCode) : Shown
    data object Used : Shown
    data object Expired : Shown
    data object Failed : Shown
}

/** The code to type on a new device of the user. Closed, it doesn't work any more. */
@Composable
fun ShowVerificationCodeSheet(codes: VerificationCodes, onDismiss: () -> Unit) {
    var shown by remember { mutableStateOf<Shown>(Shown.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        shown = Shown.Loading
        val code = codes.create().onFailure { Timber.e(it, "Couldn't create a verification code") }.getOrNull()
        if (code == null) {
            shown = Shown.Failed
            return@LaunchedEffect
        }
        shown = Shown.Code(code)
        try {
            while (shown is Shown.Code) {
                delay(CHECK_INTERVAL)
                when {
                    codes.isWaiting().getOrNull() == false -> shown = Shown.Used
                    System.currentTimeMillis() > code.expiresAtMillis -> shown = Shown.Expired
                }
            }
        } finally {
            if (shown != Shown.Used) withContext(NonCancellable) { codes.withdraw() }
        }
    }
    VerificationSheet(title = "Verify another device", onDismiss = onDismiss) {
        when (val state = shown) {
            Shown.Used -> {
                Explanation("The other device is verified.")
                WideButton("Done", onClick = onDismiss)
            }
            Shown.Expired -> {
                Explanation("This code has expired. Get a new one if you still need it.")
                WideButton("New code", onClick = { attempt++ })
            }
            Shown.Failed -> {
                Explanation("Couldn't make a code. Check your connection and try again.")
                WideButton("Try again", onClick = { attempt++ })
            }
            Shown.Loading, is Shown.Code -> CodeToEnter((state as? Shown.Code)?.code)
        }
    }
}

@Composable
private fun CodeToEnter(code: VerificationCode?) {
    val context = LocalContext.current
    var isCopied by remember(code) { mutableStateOf(false) }
    Explanation(
        "1. Open Telemat on the device you want to verify.\n" +
            "2. Where it asks to unlock your encrypted chats, choose “Enter a code”.\n" +
            "3. Type or paste this code:"
    )
    SelectionContainer {
        Text(
            text = code?.formatted ?: "…",
            style = ElementTheme.typography.fontHeadingMdBold.copy(fontFamily = FontFamily.Monospace),
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ElementTheme.colors.bgSubtleSecondary)
                .padding(vertical = 16.dp),
        )
    }
    Text(
        text = "It works once, for 10 minutes, while this is open. Whoever has it can read your messages: only enter it on your own " +
            "device, never send it to anyone.",
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textSecondary,
    )
    WideButton(
        text = if (isCopied) "Copied" else "Copy",
        enabled = code != null,
        onClick = {
            code?.let { context.copySensitive(it.formatted) }
            isCopied = true
        },
    )
}

/** Asks for the code a verified device shows, to verify this one. */
@Composable
fun EnterVerificationCodeSheet(codes: VerificationCodes, onVerified: () -> Unit, onDismiss: () -> Unit) {
    val coroutineScope = rememberCoroutineScope()
    val textState = rememberTextFieldState()
    val text = textState.text.toString()
    var error by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }
    LaunchedEffect(text) { error = null }
    val isComplete = VerificationCode.normalize(text).length == VerificationCode.LENGTH

    fun submit() {
        // Read now: the button may hold on to this function from before the code was typed.
        val entered = textState.text.toString()
        if (VerificationCode.normalize(entered).length != VerificationCode.LENGTH || isVerifying) return
        isVerifying = true
        error = null
        coroutineScope.launch {
            codes.enter(entered).fold(
                onSuccess = { onVerified() },
                onFailure = {
                    Timber.w(it, "Couldn't verify with a code")
                    error = if (it is WrongVerificationCodeException) it.message else "It didn't work. Check your connection and try again."
                    isVerifying = false
                },
            )
        }
    }
    VerificationSheet(title = "Enter a code", onDismiss = onDismiss) {
        Explanation(
            "On a device where you already read your messages, open Telemat and then:\n" +
                "•  in the Android app: Settings → Verify another device\n" +
                "•  in a browser: Settings → Devices → Verify another device"
        )
        TextField(
            state = textState,
            label = "Code from the other device",
            placeholder = "XXXX-XXXX-XXXX-XXXX",
            supportingText = error,
            validity = if (error == null) TextFieldValidity.None else TextFieldValidity.Invalid,
            readOnly = isVerifying,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            onKeyboardAction = { submit() },
            modifier = Modifier.fillMaxWidth(),
        )
        WideButton(
            text = if (isVerifying) "Verifying…" else "Verify this device",
            enabled = isComplete && !isVerifying,
            showProgress = isVerifying,
            onClick = { submit() },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VerificationSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(text = title, style = ElementTheme.typography.fontHeadingSmMedium)
            content()
        }
    }
}

@Composable
private fun Explanation(text: String) {
    Text(text = text, style = ElementTheme.typography.fontBodyMdRegular)
}

@Composable
private fun WideButton(text: String, onClick: () -> Unit, enabled: Boolean = true, showProgress: Boolean = false) {
    Button(text = text, onClick = onClick, enabled = enabled, showProgress = showProgress, modifier = Modifier.fillMaxWidth())
}

/** Without the system showing what was copied. */
private fun Context.copySensitive(text: String) {
    val clip = ClipData.newPlainText("Telemat", text)
    clip.description.extras = PersistableBundle().apply {
        // ClipDescription.EXTRA_IS_SENSITIVE, which is from Android 13
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
}
