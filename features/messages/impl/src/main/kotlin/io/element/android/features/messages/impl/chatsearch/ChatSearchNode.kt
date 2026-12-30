/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.chatsearch

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.libraries.androidutils.system.openUrlInExternalApp
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.core.EventId

/** Search in the chat like Telegram's: messages, and the media, files, links, music and voice messages sent in it. */
@ContributesNode(RoomScope::class)
@AssistedInject
class ChatSearchNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val presenter: ChatSearchPresenter,
) : Node(buildContext, plugins = plugins) {
    interface Callback : Plugin {
        fun openAttachment(item: FoundItem, attachment: FoundContent.Attachment)
        fun viewInTimeline(eventId: EventId)
    }

    private val callback: Callback = callback()

    @Composable
    override fun View(modifier: Modifier) {
        val context = LocalContext.current
        ChatSearchView(
            state = presenter.present(),
            onBackClick = this::navigateUp,
            onItemClick = { item ->
                when (val content = item.content) {
                    is FoundContent.Attachment -> callback.openAttachment(item, content)
                    is FoundContent.Link -> context.openUrlInExternalApp(content.url)
                    is FoundContent.Text -> callback.viewInTimeline(item.eventId)
                }
            },
            onShowInChat = callback::viewInTimeline,
            findDay = presenter::firstEventOf,
            modifier = modifier,
        )
    }
}
