/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.compound.colors.SemanticColorsLightDark
import io.element.android.compound.theme.ForcedDarkElementTheme
import io.element.android.features.contentscanner.api.ContentScannerService
import io.element.android.features.enterprise.api.EnterpriseService
import io.element.android.features.viewfolder.api.TextFileViewer
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.inputs
import io.element.android.libraries.audio.api.AudioFocus
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.ui.media.contentvalidation.ContentValidationValue
import io.element.android.libraries.matrix.ui.media.contentvalidation.NoopEventContentValidationCache
import io.element.android.libraries.mediaviewer.api.MediaViewerEntryPoint
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import io.element.android.libraries.mediaviewer.api.local.LocalMediaFactory
import io.element.android.libraries.mediaviewer.impl.details.MediaBottomSheetState
import io.element.android.libraries.mediaviewer.impl.local.LocalMediaActions
import io.element.android.libraries.network.HomeserverApi
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.launch

/**
 * Telemat: shows profile pictures where no room is open, from a profile opened with a link for instance.
 * [MediaViewerNode] needs a room.
 */
@ContributesNode(SessionScope::class)
@AssistedInject
class ProfilePhotosNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    api: HomeserverApi,
    dateFormatter: DateFormatter,
    mediaLoader: MatrixMediaLoader,
    localMediaFactory: LocalMediaFactory,
    coroutineDispatchers: CoroutineDispatchers,
    systemClock: SystemClock,
    pagerKeysHandler: PagerKeysHandler,
    private val localMediaActions: LocalMediaActions,
    private val textFileViewer: TextFileViewer,
    private val audioFocus: AudioFocus,
    private val sessionId: SessionId,
    private val enterpriseService: EnterpriseService,
) : Node(buildContext, plugins = plugins) {
    private val callback: MediaViewerEntryPoint.Callback = callback()
    private val snackbarDispatcher = SnackbarDispatcher()

    private val dataSource = MediaViewerDataSource(
        mode = MediaViewerEntryPoint.MediaViewerMode.TimelineImagesAndVideos(Timeline.Mode.Media),
        coroutineScope = lifecycleScope,
        dispatcher = coroutineDispatchers.computation,
        galleryDataSource = ProfilePhotosDataSource(
            params = inputs<MediaViewerEntryPoint.Params.Avatar>(),
            sessionId = sessionId,
            roomId = null,
            api = api,
            dateFormatter = dateFormatter,
            systemClock = systemClock,
        ),
        mediaLoader = mediaLoader,
        localMediaFactory = localMediaFactory,
        systemClock = systemClock,
        pagerKeysHandler = pagerKeysHandler,
        // The scanner belongs to a room, and there is only one in the Pro version.
        contentScannerService = ContentScannerService { mediaSources, state ->
            mediaSources.forEach { state.update(it.safeUrl, ContentValidationValue.Valid) }
        },
        contentValidationCache = NoopEventContentValidationCache(),
    )

    @Composable
    private fun present(): MediaViewerState {
        val coroutineScope = rememberCoroutineScope()
        var currentIndex by remember { mutableIntStateOf(0) }
        val data by dataSource.produceState { flow -> flow.collect { value = it } }
        val snackbarMessage by snackbarDispatcher.collectSnackbarMessageAsState()

        DisposableEffect(Unit) {
            dataSource.setup(coroutineScope)
            onDispose { dataSource.dispose() }
        }
        localMediaActions.Configure()

        fun withMedia(page: MediaViewerPageData.MediaViewerData, action: suspend (LocalMedia) -> Result<Unit>, onSuccess: () -> Unit = {}) {
            val media = page.downloadedMedia.value.dataOrNull() ?: return
            coroutineScope.launch {
                action(media)
                    .onSuccess { onSuccess() }
                    .onFailure { snackbarDispatcher.post(SnackbarMessage(CommonStrings.error_unknown)) }
            }
        }

        fun handleEvent(event: MediaViewerEvent) {
            when (event) {
                is MediaViewerEvent.LoadMedia -> coroutineScope.launch { dataSource.loadMedia(event.data) }
                is MediaViewerEvent.CancelLoadingMedia -> dataSource.cancelLoadingMedia(event.data)
                is MediaViewerEvent.ClearLoadingError -> dataSource.clearLoadingError(event.data)
                is MediaViewerEvent.SaveOnDisk -> withMedia(event.data, localMediaActions::saveOnDisk) {
                    snackbarDispatcher.post(SnackbarMessage(CommonStrings.common_file_saved_on_disk_android))
                }
                is MediaViewerEvent.Share -> withMedia(event.data, localMediaActions::share)
                is MediaViewerEvent.OpenWith -> withMedia(event.data, localMediaActions::open)
                is MediaViewerEvent.OnNavigateTo -> currentIndex = event.index
                is MediaViewerEvent.LoadMore -> coroutineScope.launch { dataSource.loadMore(event.direction) }
                is MediaViewerEvent.ValidateMedia -> coroutineScope.launch {
                    dataSource.validateMedia(event.mediaSource, event.thumbnailMediaSource)
                }
                // These are about the message a media was sent in
                is MediaViewerEvent.Delete,
                is MediaViewerEvent.ViewInTimeline,
                is MediaViewerEvent.Forward,
                is MediaViewerEvent.OpenInfo,
                is MediaViewerEvent.ConfirmDelete,
                MediaViewerEvent.CloseBottomSheet -> Unit
            }
        }

        return MediaViewerState(
            initiallySelectedEventId = null,
            listData = data,
            currentIndex = currentIndex,
            snackbarMessage = snackbarMessage,
            canShowInfo = false,
            mediaBottomSheetState = MediaBottomSheetState.Hidden,
            currentUserId = sessionId,
            isOldestFirst = false,
            eventSink = ::handleEvent,
        )
    }

    @Composable
    override fun View(modifier: Modifier) {
        val colors by remember {
            enterpriseService.semanticColorsFlow(sessionId = sessionId)
        }.collectAsState(SemanticColorsLightDark.default)
        ForcedDarkElementTheme(colors = colors) {
            MediaViewerView(
                state = present(),
                textFileViewer = textFileViewer,
                modifier = modifier,
                audioFocus = audioFocus,
                onBackClick = callback::onDone,
            )
        }
    }
}
