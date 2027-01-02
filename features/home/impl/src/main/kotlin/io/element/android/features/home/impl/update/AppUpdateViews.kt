/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.R
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text

/** Like Telegram's "Update Telegram" button at the bottom of the chat list, which updates the app where it is. */
@Composable
internal fun UpdateAppButton(
    release: AppRelease,
    install: AppInstall,
    onInstall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Button(
        text = when (install) {
            AppInstall.Idle -> stringResource(R.string.screen_roomlist_update_app)
            is AppInstall.Downloading -> "Downloading ${install.percent}%"
            AppInstall.Installing -> "Updating, Telemat closes"
            AppInstall.Failed -> "Update didn't work, open its page"
        },
        leadingIcon = IconSource.Vector(CompoundIcons.Download()).takeIf { install is AppInstall.Idle },
        showProgress = install is AppInstall.Installing,
        size = ButtonSize.Small,
        onClick = {
            when (install) {
                AppInstall.Idle -> if (release.apkUrl == null) context.openUpdate(release) else onInstall()
                AppInstall.Failed -> context.openUpdate(release)
                is AppInstall.Downloading,
                AppInstall.Installing -> Unit
            }
        },
        modifier = modifier,
    )
}

/** What changed in the version that was just installed, shown once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WhatsNewBottomSheet(
    release: AppRelease,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text(
            text = stringResource(R.string.screen_roomlist_whats_new),
            style = ElementTheme.typography.fontHeadingSmMedium,
            color = ElementTheme.colors.textPrimary,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Text(
            text = release.tag,
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        )
        Text(
            text = formatNotes(release.notes),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textPrimary,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        )
        Button(
            text = stringResource(R.string.screen_roomlist_whats_new_ok),
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        )
    }
}

private val BOLD = Regex("\\*\\*(.+?)\\*\\*")

/** The release notes' Markdown as far as they use it: lists, headings and bold. */
internal fun formatNotes(notes: String): AnnotatedString = buildAnnotatedString {
    val text = notes.trim().lines().joinToString("\n") { line ->
        line.replaceFirst(Regex("^[-*] "), "• ").replaceFirst(Regex("^#+ (.+)$"), "**$1**")
    }
    var end = 0
    BOLD.findAll(text).forEach { match ->
        append(text.substring(end, match.range.first))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(match.groupValues[1]) }
        end = match.range.last + 1
    }
    append(text.substring(end))
}

// Obtainium installs the update and keeps tracking it; without it, the release page has the APK.
private fun Context.openUpdate(release: AppRelease) {
    val obtainium = OBTAINIUM_PACKAGES.firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
    val intent = obtainium ?: Intent(Intent.ACTION_VIEW, release.url.toUri())
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Intent.ACTION_VIEW, release.url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private val OBTAINIUM_PACKAGES = listOf("dev.imranr.obtainium", "dev.imranr.obtainium.fdroid")
