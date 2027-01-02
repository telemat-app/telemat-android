/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.features.announcement.api.Announcement
import io.element.android.features.announcement.api.AnnouncementService
import io.element.android.features.home.impl.roomlist.RoomListState
import io.element.android.features.home.impl.scheduled.laterSummary
import io.element.android.features.home.impl.spaces.HomeSpacesState
import io.element.android.features.home.impl.update.AppInstaller
import io.element.android.features.home.impl.update.AppUpdateChecker
import io.element.android.features.preferences.impl.TelematSettings
import io.element.android.features.rageshake.api.RageshakeFeatureAvailability
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.indicator.api.IndicatorService
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.sync.SyncService
import io.element.android.libraries.matrix.api.telemat.Focus
import io.element.android.libraries.matrix.ui.scheduled.rememberScheduledMessages
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Optional
import kotlin.jvm.optionals.getOrNull

@Inject
class HomePresenter(
    private val client: MatrixClient,
    private val syncService: SyncService,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val indicatorService: IndicatorService,
    private val roomListPresenter: Presenter<RoomListState>,
    private val homeSpacesPresenter: Presenter<HomeSpacesState>,
    private val rageshakeFeatureAvailability: RageshakeFeatureAvailability,
    private val sessionStore: SessionStore,
    private val announcementService: AnnouncementService,
    private val featureFlagService: FeatureFlagService,
    @AppCoroutineScope
    private val appCoroutineScope: CoroutineScope,
    private val appUpdateChecker: AppUpdateChecker,
    private val appInstaller: AppInstaller,
    private val appPreferencesStore: AppPreferencesStore,
) : Presenter<HomeState> {
    private val currentUserWithNeighborsBuilder = CurrentUserWithNeighborsBuilder()

    @Composable
    override fun present(): HomeState {
        val coroutineScope = rememberCoroutineScope()
        val matrixUser by client.userProfile.collectAsState()
        val totalUnreadCount by client.totalUnreadCountFlow.collectAsState()
        val currentUserAndNeighbors by remember {
            combine(
                client.userProfile,
                sessionStore.sessionsFlow(),
                currentUserWithNeighborsBuilder::build,
            )
        }.collectAsState(initial = persistentListOf(matrixUser))
        val isOnline by syncService.isOnline.collectAsState()
        val canReportBug by remember { rageshakeFeatureAvailability.isAvailable() }.collectAsState(false)
        val showMultiAccountAnnouncement by remember {
            combine(
                announcementService.announcementsToShowFlow(),
                featureFlagService.isFeatureEnabledFlow(FeatureFlags.MultiAccount),
                sessionStore.sessionsFlow(),
            ) { announcements, isMultiAccountEnabled, sessions ->
                // Do not announce the feature to users who already have several accounts
                isMultiAccountEnabled && sessions.size == 1 && announcements.contains(Announcement.MultiAccount)
            }
        }.collectAsState(false)
        LaunchedEffect(Unit) {
            // The user already uses several accounts, so the feature does not need to be announced anymore,
            // even if they later remove accounts.
            combine(
                announcementService.announcementsToShowFlow(),
                sessionStore.sessionsFlow(),
            ) { announcements, sessions ->
                announcements.contains(Announcement.MultiAccount) && sessions.size > 1
            }
                .filter { it }
                .collect {
                    announcementService.onAnnouncementDismissed(Announcement.MultiAccount)
                }
        }
        val roomListState = roomListPresenter.present()
        val homeSpacesState = homeSpacesPresenter.present()
        var currentHomeNavigationBarItemOrdinal by rememberSaveable { mutableIntStateOf(HomeNavigationBarItem.Chats.ordinal) }
        val currentHomeNavigationBarItem by remember {
            derivedStateOf {
                HomeNavigationBarItem.from(currentHomeNavigationBarItemOrdinal)
            }
        }
        LaunchedEffect(Unit) {
            // Force a refresh of the profile
            client.getUserProfile()
        }
        LaunchedEffect(Unit) {
            appUpdateChecker.check()
        }
        LaunchedEffect(Unit) {
            // Telemat's settings kept on the account, which the web app or another device may have changed.
            TelematSettings.follow(client, appPreferencesStore)
        }
        val appUpdates by appUpdateChecker.updatesFlow.collectAsState()
        val appInstall by appInstaller.state.collectAsState()
        val scheduledMessages = rememberScheduledMessages(client.scheduledMessagesService)
        val reminders by client.telemat.reminders.state.collectAsState()
        // Moves on when the next reminder is due.
        val now by produceState(System.currentTimeMillis(), reminders) {
            while (true) {
                val time = System.currentTimeMillis()
                // Only when one was due meanwhile, or the screen would be drawn again for nothing.
                if (reminders.all.any { it.at in value..time }) value = time
                val next = reminders.all.mapNotNull { it.at }.filter { it > time }.minOrNull() ?: break
                delay(next - time)
            }
        }
        val laterRooms = remember(scheduledMessages, reminders) {
            (scheduledMessages.map { it.roomId } + reminders.all.filter { it.at != null }.map { it.roomId }).toSet()
        }
        val laterRoomNames by produceState(emptyMap<RoomId, String?>(), laterRooms) {
            if (laterRooms.isEmpty()) return@produceState
            combine(laterRooms.map { roomId -> client.getRoomInfoFlow(roomId).map { roomId to it.getOrNull()?.name } }) { it.toMap() }
                .distinctUntilChanged()
                .collect { value = it }
        }
        // Avatar indicator
        val showAvatarIndicator by indicatorService.showRoomListTopBarIndicator()

        fun handleEvent(event: HomeEvent) {
            when (event) {
                is HomeEvent.SelectHomeNavigationBarItem -> {
                    currentHomeNavigationBarItemOrdinal = event.item.ordinal
                }
                // The user is switching account, which destroys this presenter, so use the app scope to not be cancelled.
                HomeEvent.DismissSwipeAvatarAnnouncement -> appCoroutineScope.launch {
                    announcementService.onAnnouncementDismissed(Announcement.SwipeAvatarToSwitchAccount)
                }
                HomeEvent.DismissMultiAccountAnnouncement -> coroutineScope.launch {
                    announcementService.onAnnouncementDismissed(Announcement.MultiAccount)
                }
                HomeEvent.DismissWhatsNew -> appUpdateChecker.dismissWhatsNew()
                HomeEvent.InstallUpdate -> appUpdates.available?.let(appInstaller::install)
            }
        }

        val snackbarMessage by snackbarDispatcher.collectSnackbarMessageAsState()
        return HomeState(
            currentUserAndNeighbors = currentUserAndNeighbors,
            showAvatarIndicator = showAvatarIndicator,
            hasNetworkConnection = isOnline,
            currentHomeNavigationBarItem = currentHomeNavigationBarItem,
            roomListState = roomListState,
            homeSpacesState = homeSpacesState,
            snackbarMessage = snackbarMessage,
            canReportBug = canReportBug,
            showMultiAccountAnnouncement = showMultiAccountAnnouncement,
            totalUnreadCount = (totalUnreadCount - roomListState.archivedNotificationCount).coerceAtLeast(0),
            eventSink = ::handleEvent,
            appUpdates = appUpdates,
            appInstall = appInstall,
            later = laterSummary(scheduledMessages, reminders.all, now, laterRoomNames::get),
            onEndFocus = { client.sessionCoroutineScope.launch { client.telemat.settings.changeCalm { it.copy(focus = Focus()) } } },
        )
    }
}
