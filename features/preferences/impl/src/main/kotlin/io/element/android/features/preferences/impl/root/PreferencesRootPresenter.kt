/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.compound.theme.Theme
import io.element.android.compound.theme.mapToTheme
import io.element.android.features.location.api.LocationService
import io.element.android.features.preferences.impl.TelematSettings
import io.element.android.features.preferences.impl.account.PreferencesAccountState
import io.element.android.features.preferences.impl.accounts.BridgeAccess
import io.element.android.features.preferences.impl.assistant.AssistantSettings
import io.element.android.features.preferences.impl.assistant.assistantLanguages
import io.element.android.features.preferences.impl.invite.canInviteToServer
import io.element.android.features.preferences.impl.userstatus.UserStatusState
import io.element.android.features.preferences.impl.utils.ShowDeveloperSettingsProvider
import io.element.android.features.preferences.impl.whatsappmedia.WhatsAppMediaRecovery
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.user.toMatrixUser
import io.element.android.libraries.matrix.ui.components.switchaccount.OtherAccount
import io.element.android.libraries.preferences.api.store.AccentColor
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.preferences.api.store.MessageTextSize
import io.element.android.libraries.preferences.api.store.PhotoGroupDisplay
import io.element.android.libraries.sessionstorage.api.SessionData
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.services.analytics.api.AnalyticsService
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class PreferencesRootPresenter(
    private val matrixClient: MatrixClient,
    private val analyticsService: AnalyticsService,
    private val versionFormatter: VersionFormatter,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val showDeveloperSettingsProvider: ShowDeveloperSettingsProvider,
    private val featureFlagService: FeatureFlagService,
    private val locationService: LocationService,
    private val sessionStore: SessionStore,
    private val matrixClientProvider: MatrixClientProvider,
    private val appPreferencesStore: AppPreferencesStore,
    private val userStatusPresenter: Presenter<UserStatusState>,
    private val preferencesAccountPresenter: Presenter<PreferencesAccountState>,
    private val whatsAppMediaRecovery: WhatsAppMediaRecovery,
    private val homeserverTokens: HomeserverTokens,
    @SessionCoroutineScope
    private val sessionCoroutineScope: CoroutineScope,
) : Presenter<PreferencesRootState> {
    @Composable
    override fun present(): PreferencesRootState {
        val coroutineScope = rememberCoroutineScope()
        val matrixUser = matrixClient.userProfile.collectAsState()
        val whatsAppMediaRecoveryState by whatsAppMediaRecovery.stateFlow.collectAsState()
        val accentColor by remember { appPreferencesStore.getAccentColorFlow() }.collectAsState(AccentColor.DEFAULT)
        val photoGroups by remember { appPreferencesStore.getPhotoGroupDisplayFlow() }.collectAsState(PhotoGroupDisplay.Auto)
        val sendVoiceTranscript by remember { appPreferencesStore.getSendVoiceTranscriptFlow() }.collectAsState(false)
        val serverTranscription by remember { appPreferencesStore.getServerTranscriptionFlow() }.collectAsState(false)
        var transcriptionLanguages by remember { mutableStateOf(TelematSettings.Languages()) }
        LaunchedEffect(Unit) { transcriptionLanguages = TelematSettings.languages(matrixClient) }
        val bridgeAccess by produceState<BridgeAccess?>(null) {
            value = sessionStore.getSession(matrixClient.sessionId.value)?.let { BridgeAccess(it.homeserverUrl, matrixClient.sessionId, homeserverTokens, matrixClient.encryptionService) }
        }
        val canInviteToServer by produceState(false, bridgeAccess) {
            value = bridgeAccess?.let { canInviteToServer(it) } ?: false
        }
        val accountSettings by matrixClient.telemat.settings.flow.collectAsState()
        val assistantLanguages by produceState(emptyList<String>(), bridgeAccess) {
            value = bridgeAccess?.let { assistantLanguages(it) }.orEmpty()
        }
        LaunchedEffect(Unit) {
            // The settings may have been changed on another device or in the web app.
            TelematSettings.follow(matrixClient, appPreferencesStore)
        }
        LaunchedEffect(Unit) {
            // Force a refresh of the profile
            matrixClient.getUserProfile()
        }
        val preferencesAccountState = preferencesAccountPresenter.present()
        val isMultiAccountEnabled by remember {
            featureFlagService.isFeatureEnabledFlow(FeatureFlags.MultiAccount)
        }.collectAsState(initial = false)
        val isOtherAccountsSectionExpanded by remember {
            appPreferencesStore.isOtherAccountsExpandedFlow()
        }.collectAsState(initial = true)
        val isUserStatusSupported by produceState(false) {
            value = matrixClient.isUserStatusSupported().getOrDefault(false)
        }
        val userStatusState = if (isUserStatusSupported) userStatusPresenter.present() else null
        val isBlackThemeAllowed by remember {
            featureFlagService.isFeatureEnabledFlow(FeatureFlags.AllowBlackTheme)
        }.collectAsState(initial = false)
        val theme = remember(isBlackThemeAllowed) {
            appPreferencesStore.getThemeFlow().mapToTheme(isBlackThemeAllowed)
        }.collectAsState(initial = Theme.System)

        val messageTextSize by remember {
            appPreferencesStore.getMessageTextSizeFlow()
        }.collectAsState(initial = MessageTextSize.DEFAULT)

        val otherSessions by remember {
            sessionStore.sessionsFlow()
                .map { list -> list.filter { it.userId != matrixClient.sessionId.value } }
                .flatMapLatest { sessions ->
                    if (sessions.isEmpty()) {
                        flowOf(persistentListOf())
                    } else {
                        combine(
                            sessions.map { sessionData -> otherAccountFlow(sessionData) }
                        ) { it.toImmutableList() }
                    }
                }
        }.collectAsState(initial = persistentListOf())

        val themeOption by remember {
            derivedStateOf {
                when (theme.value) {
                    Theme.System -> ThemeOption.System
                    Theme.Dark -> ThemeOption.Dark
                    Theme.Black -> ThemeOption.Black
                    Theme.Light -> ThemeOption.Light
                }
            }
        }

        val availableThemeOptions = remember(isBlackThemeAllowed) {
            if (isBlackThemeAllowed) {
                ThemeOption.entries
            } else {
                ThemeOption.entries.filterNot { it == ThemeOption.Black }
            }.toImmutableList()
        }

        val snackbarMessage by snackbarDispatcher.collectSnackbarMessageAsState()
        val hasAnalyticsProviders = remember { analyticsService.getAvailableAnalyticsProviders().isNotEmpty() }

        val showLabsItem = remember { featureFlagService.getAvailableFeatures(isInLabs = true).isNotEmpty() }

        val showDeveloperSettings by showDeveloperSettingsProvider.showDeveloperSettings.collectAsState()

        val isLocationServiceAvailable by remember { locationService.isServiceAvailable() }.collectAsState()

        fun handleEvent(event: PreferencesRootEvent) {
            when (event) {
                is PreferencesRootEvent.RecoverWhatsAppMedia -> whatsAppMediaRecovery.start(event.folder)
                is PreferencesRootEvent.SetAccentColor -> sessionCoroutineScope.launch { appPreferencesStore.setAccentColor(event.color) }
                is PreferencesRootEvent.SetPhotoGroups -> sessionCoroutineScope.launch {
                    appPreferencesStore.setPhotoGroupDisplay(event.option.display)
                    TelematSettings.setPhotoGroups(matrixClient, event.option.display)
                }
                is PreferencesRootEvent.SetSendVoiceTranscript -> sessionCoroutineScope.launch {
                    // The text comes from the server's speech-to-text, so it's turned on with it (the view asked).
                    if (event.enabled) TelematSettings.setServerTranscription(matrixClient, appPreferencesStore, true)
                    appPreferencesStore.setSendVoiceTranscript(event.enabled)
                    TelematSettings.setSendVoiceTranscript(matrixClient, event.enabled)
                }
                is PreferencesRootEvent.SetTranscriptionLanguages -> {
                    transcriptionLanguages = event.languages
                    sessionCoroutineScope.launch { TelematSettings.setLanguages(matrixClient, event.languages) }
                }
                is PreferencesRootEvent.SetServerTranscription -> sessionCoroutineScope.launch {
                    TelematSettings.setServerTranscription(matrixClient, appPreferencesStore, event.enabled)
                }
                is PreferencesRootEvent.SetKeepDeleted -> sessionCoroutineScope.launch {
                    matrixClient.telemat.settings.setKeepDeleted(event.isKept)
                }
                PreferencesRootEvent.EraseDeleted -> sessionCoroutineScope.launch {
                    val text = matrixClient.deletedMessagesService.erase(null).fold(
                        onSuccess = { "All copies deleted" },
                        onFailure = { "Couldn't delete them. Check your connection and try again." },
                    )
                    snackbarDispatcher.post(SnackbarMessage(messageResId = 0, text = text))
                }
                is PreferencesRootEvent.SetUndoSend -> sessionCoroutineScope.launch {
                    matrixClient.telemat.settings.setUndoSend(event.option.undoSend)
                }
                is PreferencesRootEvent.SetAssistantAllowed -> sessionCoroutineScope.launch {
                    matrixClient.telemat.settings.setServerAssistant(event.isAllowed)
                }
                is PreferencesRootEvent.SetAssistantLanguage -> sessionCoroutineScope.launch {
                    matrixClient.telemat.settings.setAssistantLanguage(event.code)
                }
                is PreferencesRootEvent.SetCallSummary -> sessionCoroutineScope.launch {
                    matrixClient.telemat.settings.setCallSummary(event.isEnabled)
                }
                is PreferencesRootEvent.OnVersionInfoClick -> {
                    showDeveloperSettingsProvider.unlockDeveloperSettings(coroutineScope)
                }
                PreferencesRootEvent.ToggleOtherAccountsExpanded -> coroutineScope.launch {
                    appPreferencesStore.setOtherAccountsExpanded(!isOtherAccountsSectionExpanded)
                }
                is PreferencesRootEvent.SetTheme -> sessionCoroutineScope.launch {
                    when (event.theme) {
                        ThemeOption.System -> appPreferencesStore.setTheme(Theme.System.name)
                        ThemeOption.Dark -> appPreferencesStore.setTheme(Theme.Dark.name)
                        ThemeOption.Black -> appPreferencesStore.setTheme(Theme.Black.name)
                        ThemeOption.Light -> appPreferencesStore.setTheme(Theme.Light.name)
                    }
                }
            }
        }

        val sessionVerifiedStatus by matrixClient.sessionVerificationService.sessionVerifiedStatus.collectAsState()
        val isOnByDefault by matrixClient.deletedMessagesService.isOnByDefault.collectAsState()
        LaunchedEffect(Unit) { matrixClient.deletedMessagesService.refresh() }

        return PreferencesRootState(
            myUser = matrixUser.value,
            userStatusState = userStatusState,
            verificationCodes = matrixClient.verificationCodes.takeIf { sessionVerifiedStatus.isVerified() },
            preferencesAccountState = preferencesAccountState,
            theme = themeOption,
            messageTextSize = messageTextSize,
            accentColor = accentColor,
            photoGroups = PhotoGroupOption.of(photoGroups),
            accountSettings = matrixClient.telemat.settings,
            hasFavorites = { matrixClient.roomListService.allRooms.summaries.first().any { it.info.isFavorite } },
            sendVoiceTranscript = sendVoiceTranscript,
            serverTranscription = serverTranscription,
            transcriptionLanguages = transcriptionLanguages,
            undoSend = UndoSendOption.of(accountSettings.undoSend),
            isKeepingDeleted = isOnByDefault?.let { accountSettings.keepDeleted ?: it },
            assistant = AssistantSettings(
                isAllowed = accountSettings.serverAssistant,
                language = accountSettings.assistantLanguage,
                languages = assistantLanguages,
                isSummingUpCalls = accountSettings.callSummary == true,
            ),
            bridgeAccess = bridgeAccess,
            canInviteToServer = canInviteToServer,
            availableThemeOptions = availableThemeOptions,
            version = remember { versionFormatter.get() },
            isMultiAccountEnabled = isMultiAccountEnabled,
            isOtherAccountsSectionExpanded = isOtherAccountsSectionExpanded,
            otherSessions = otherSessions,
            showAnalyticsSettings = hasAnalyticsProviders,
            showDeveloperSettings = showDeveloperSettings,
            showLabsItem = showLabsItem,
            showLocationSettings = isLocationServiceAvailable,
            snackbarMessage = snackbarMessage,
            whatsAppMediaRecovery = whatsAppMediaRecoveryState,
            eventSink = ::handleEvent,
        )
    }

    /**
     * Build the [OtherAccount] data for a session which is not the current one.
     */
    private fun otherAccountFlow(sessionData: SessionData): Flow<OtherAccount> = flow {
        val user = sessionData.toMatrixUser()
        val client = matrixClientProvider.getOrNull(SessionId(sessionData.userId))
        if (client == null) {
            emit(OtherAccount(user = user, unreadCount = 0))
        } else {
            emitAll(
                combine(client.userProfile, client.totalUnreadCountFlow) { profile, unreadCount ->
                    // Don't use userProfile directly so we don't lose avatarThumbnail
                    OtherAccount(
                        user = user.copy(displayedStatus = profile.displayedStatus, rawStatus = profile.rawStatus),
                        unreadCount = unreadCount.toInt(),
                    )
                }
            )
        }
    }
}
