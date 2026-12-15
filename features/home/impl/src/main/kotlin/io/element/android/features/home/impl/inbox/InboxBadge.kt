/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.inbox

import kotlinx.collections.immutable.persistentMapOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableMap

/**
 * The inbox of each room, for the badge on its avatar that tells which messenger a chat is from, e.g. two chats
 * with the same person on Telegram and on WhatsApp.
 *
 * @param bridged the inbox of each bridged room: the other rooms are in the Matrix inbox.
 */
@Immutable
data class RoomInboxes(
    private val bridged: ImmutableMap<RoomId, Inbox.Network>,
    private val accountNumbers: ImmutableMap<RoomId, Int> = persistentMapOf(),
) {
    fun of(roomId: RoomId): Inbox = bridged[roomId] ?: Inbox.Matrix

    /** Which of its messenger's accounts a room is of, from 1, when the messenger has several. */
    fun accountNumber(roomId: RoomId): Int? = accountNumbers[roomId]
}

/** Null when there are no badges to show: no bridge is set up, or the list only has the rooms of one inbox. */
val LocalRoomInboxes = staticCompositionLocalOf<RoomInboxes?> { null }

/** [avatar] with the badge of the inbox of [roomId] at its bottom end, when [LocalRoomInboxes] has one. */
@Composable
internal fun InboxBadgedAvatar(
    roomId: RoomId,
    avatarSize: Dp,
    modifier: Modifier = Modifier,
    avatar: @Composable () -> Unit,
) {
    val roomInboxes = LocalRoomInboxes.current
    val inbox = roomInboxes?.of(roomId)
    val accountNumber = roomInboxes?.accountNumber(roomId)
    Box(modifier = modifier) {
        avatar()
        if (inbox != null) {
            val size = if (avatarSize >= 40.dp) 18.dp else 14.dp
            InboxBadge(
                inbox = inbox,
                size = size,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 3.dp, y = 3.dp),
            )
            // Which account of the messenger, when it has several: the same person can be there twice.
            if (accountNumber != null) {
                Text(
                    text = accountNumber.toString(),
                    color = ElementTheme.colors.textOnSolidPrimary,
                    style = TextStyle(fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 3.dp - size + 2.dp, y = 3.dp)
                        .background(ElementTheme.colors.bgActionPrimaryRest, CircleShape)
                        .padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
internal fun InboxBadge(
    inbox: Inbox,
    size: Dp,
    modifier: Modifier = Modifier,
    borderColor: Color = ElementTheme.colors.bgCanvasDefault,
) {
    val style = inbox.badgeStyle()
    Box(
        modifier = modifier
            .size(size)
            .border(1.5.dp, borderColor, if (style.isSquare) RoundedCornerShape(size * 0.3f) else CircleShape)
            .padding(1.5.dp)
            .background(style.background, if (style.isSquare) RoundedCornerShape(size * 0.28f) else CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            style.icons.isNotEmpty() -> style.icons.forEach { (icon, scale) ->
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(size * scale),
                )
            }
            else -> Text(
                text = style.letter,
                color = Color.White,
                style = TextStyle(fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

/**
 * How a messenger's badge looks, close to its logo: [icons] are drawn over each other, at their scale of the badge.
 */
private data class BadgeStyle(
    val background: Brush,
    val icons: List<Pair<ImageVector, Float>> = emptyList(),
    val letter: String = "",
    val isSquare: Boolean = false,
)

@Composable
private fun Inbox.badgeStyle(): BadgeStyle = when (this) {
    Inbox.All, Inbox.Matrix -> BadgeStyle(background = SolidColor(Color(0xFF1A1A1A)), letter = "[m]")
    is Inbox.Account -> Inbox.Network(network).badgeStyle()
    Inbox.Bots -> BadgeStyle(background = SolidColor(Color(0xFF6B7280)), letter = "B")
    is Inbox.Space -> BadgeStyle(background = SolidColor(Color(0xFF6B7280)), letter = "•")
    // The name may have the account after it, e.g. "Instagram · seva", with several accounts on the network.
    is Inbox.Network -> when (name.lowercase().substringBefore(" · ")) {
        "telegram" -> BadgeStyle(background = SolidColor(Color(0xFF2AABEE)), icons = listOf(PaperPlane to 0.62f))
        "whatsapp" -> BadgeStyle(background = SolidColor(Color(0xFF25D366)), icons = listOf(WhatsAppGlyph to 0.7f))
        "instagram" -> BadgeStyle(
            background = Brush.linearGradient(listOf(Color(0xFFFEDA75), Color(0xFFFA7E1E), Color(0xFFD62976), Color(0xFF962FBF), Color(0xFF4F5BD5)), start = Offset(0f, Float.POSITIVE_INFINITY), end = Offset(Float.POSITIVE_INFINITY, 0f)),
            icons = listOf(InstagramGlyph to 0.66f),
            isSquare = true,
        )
        "fb messenger", "facebook messenger", "messenger" -> BadgeStyle(
            background = Brush.linearGradient(listOf(Color(0xFF0695FF), Color(0xFFA334FA), Color(0xFFFF6968)), start = Offset(0f, Float.POSITIVE_INFINITY), end = Offset(Float.POSITIVE_INFINITY, 0f)),
            icons = listOf(MessengerGlyph to 0.66f),
        )
        "signal" -> BadgeStyle(background = SolidColor(Color(0xFF3A76F0)), icons = listOf(SignalGlyph to 0.64f))
        else -> BadgeStyle(background = SolidColor(ElementTheme.colors.iconAccentPrimary), letter = name.take(1).uppercase())
    }
}

private fun glyph(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply(block)
        .build()

/** A round speech bubble with its tail at the bottom left, the shape of Messenger's, WhatsApp's and Signal's logos. */
private fun androidx.compose.ui.graphics.vector.PathBuilder.bubble() {
    moveTo(12f, 2.5f)
    arcTo(9.5f, 9.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 6.6f, y1 = 19.8f)
    lineTo(2.8f, 21.4f)
    lineTo(4.1f, 17.3f)
    arcTo(9.5f, 9.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 12f, y1 = 2.5f)
    close()
}

/** A paper plane, Telegram's sign. */
private val PaperPlane: ImageVector by lazy {
    glyph("PaperPlane") {
        path(fill = SolidColor(Color.White)) {
            moveTo(2.2f, 11.2f)
            lineTo(21.0f, 3.6f)
            lineTo(17.6f, 20.4f)
            lineTo(11.6f, 16.0f)
            lineTo(9.0f, 19.0f)
            lineTo(9.2f, 14.6f)
            lineTo(17.2f, 7.2f)
            lineTo(7.6f, 13.2f)
            close()
        }
    }
}

/** Messenger's bubble with its lightning bolt. */
private val MessengerGlyph: ImageVector by lazy {
    glyph("Messenger") {
        path(fill = SolidColor(Color.White)) { bubble() }
        path(fill = SolidColor(Color(0xFF7B4DFA))) {
            moveTo(6.2f, 14.6f)
            lineTo(10.6f, 9.6f)
            lineTo(13.0f, 11.9f)
            lineTo(17.8f, 9.4f)
            lineTo(13.4f, 14.4f)
            lineTo(11.0f, 12.1f)
            close()
        }
    }
}

/** WhatsApp's outlined bubble with a phone handset in it. */
private val WhatsAppGlyph: ImageVector by lazy {
    glyph("WhatsApp") {
        path(stroke = SolidColor(Color.White), strokeLineWidth = 1.9f) { bubble() }
        path(fill = SolidColor(Color.White)) {
            moveTo(8.6f, 7.4f)
            curveTo(9.1f, 7.0f, 9.6f, 7.2f, 9.8f, 7.6f)
            lineTo(10.6f, 9.4f)
            curveTo(10.8f, 9.8f, 10.6f, 10.2f, 10.3f, 10.5f)
            lineTo(9.9f, 10.9f)
            curveTo(10.5f, 12.2f, 11.6f, 13.4f, 13.0f, 14.0f)
            lineTo(13.4f, 13.6f)
            curveTo(13.7f, 13.3f, 14.1f, 13.2f, 14.5f, 13.4f)
            lineTo(16.3f, 14.2f)
            curveTo(16.7f, 14.4f, 16.9f, 14.9f, 16.5f, 15.4f)
            curveTo(15.8f, 16.4f, 14.8f, 16.8f, 13.6f, 16.4f)
            curveTo(10.8f, 15.5f, 8.4f, 13.1f, 7.5f, 10.3f)
            curveTo(7.2f, 9.2f, 7.6f, 8.1f, 8.6f, 7.4f)
            close()
        }
    }
}

/** Instagram's camera: a rounded square with the lens and the flash. */
private val InstagramGlyph: ImageVector by lazy {
    glyph("Instagram") {
        path(stroke = SolidColor(Color.White), strokeLineWidth = 2f) {
            moveTo(8.5f, 3.5f)
            lineTo(15.5f, 3.5f)
            arcTo(5f, 5f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 20.5f, y1 = 8.5f)
            lineTo(20.5f, 15.5f)
            arcTo(5f, 5f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 15.5f, y1 = 20.5f)
            lineTo(8.5f, 20.5f)
            arcTo(5f, 5f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 3.5f, y1 = 15.5f)
            lineTo(3.5f, 8.5f)
            arcTo(5f, 5f, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = 8.5f, y1 = 3.5f)
            close()
            moveTo(12f, 8f)
            arcTo(4f, 4f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 11.99f, y1 = 8f)
            close()
        }
        path(fill = SolidColor(Color.White)) {
            moveTo(16.9f, 6f)
            arcTo(1.1f, 1.1f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 16.89f, y1 = 6f)
            close()
        }
    }
}

/** Signal's bubble. */
private val SignalGlyph: ImageVector by lazy {
    glyph("Signal") {
        path(fill = SolidColor(Color.White)) { bubble() }
    }
}
