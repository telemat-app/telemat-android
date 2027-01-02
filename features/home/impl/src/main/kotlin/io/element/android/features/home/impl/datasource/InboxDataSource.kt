/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.home.impl.inbox.Inbox
import io.element.android.features.home.impl.inbox.InboxSummary
import io.element.android.features.home.impl.inbox.RoomInboxes
import io.element.android.features.preferences.impl.accounts.BridgeAccess
import io.element.android.features.preferences.impl.accounts.BridgeApi
import io.element.android.features.preferences.impl.accounts.BridgeLogin
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.telemat.OwnAccount
import io.element.android.libraries.matrix.api.timeline.item.event.RoomMembershipContent
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// Large enough to hold every room, to know which inbox each one belongs to.
private const val ALL_ROOMS_PAGE_SIZE = 10_000
private val ACCOUNTS_REFRESH = 1.minutes
private val SPACES_REFRESH_DEBOUNCE = 1.seconds

// Enough for the rooms and spaces to load on a cold start.
private val INBOXES_SETTLE_TIME = 15.seconds

// The topic of the personal space each mautrix bridge creates for its user, e.g. "Your Telegram bridged chats - name".
private val BRIDGE_SPACE_TOPIC = Regex("^Your (.+?) bridged chats(?: - (.+))?")

// The users each mautrix bridge puppets, e.g. @telegram_123:server, and its bot, e.g. @telegrambot:server, by the
// network name the bridge gives its space.
private val BRIDGE_USER = Regex("^@(?:own[0-9a-f]{10}_)?(telegram|whatsapp|signal|instagram|messenger)(?:_.+|bot):")
// The bridges' bots, e.g. @whatsappbot:server.
private val BRIDGE_BOT = Regex("^@(?:own[0-9a-f]{10}_)?(telegram|whatsapp|signal|instagram|messenger)bot:")

private val NETWORK_BY_BRIDGE = mapOf(
    "telegram" to "Telegram",
    "whatsapp" to "WhatsApp",
    "signal" to "Signal",
    "instagram" to "Instagram",
    "messenger" to "Facebook Messenger",
)

/**
 * The inboxes and the rooms in each of them.
 *
 * @param summaries the inboxes to display, empty when no bridge is set up.
 * @param filters the room list filter of each inbox in [summaries], null for one matching every room.
 * @param roomInboxes the inbox of each room, for the badges on the avatars.
 */
data class Inboxes(
    val summaries: List<InboxSummary>,
    val filters: Map<Inbox, RoomListFilter?>,
    val roomInboxes: RoomInboxes? = null,
    /** The accounts of each messenger that has several, by its tab's network name. */
    val accounts: Map<String, List<InboxSummary>> = emptyMap(),
    /** The subspaces of each tab, whose chats are in them rather than in the tab's list. */
    val subspaces: Map<Inbox, List<Subspace>> = emptyMap(),
    /** Whether it isn't known yet if there are any inboxes. */
    val isLoading: Boolean = false,
) {
    companion object {
        val NONE = Inboxes(emptyList(), emptyMap())
    }
}

/**
 * The accounts connected on the messengers, by messenger name, and what's needed to manage them; no access before the
 * session is known.
 */
data class BridgeAccounts(val access: BridgeAccess?, val logins: Map<String, List<BridgeLogin>>) {
    companion object {
        val NONE = BridgeAccounts(null, emptyMap())
    }
}

/** The rooms of the user's spaces: of each bridge's, by network name, and of the user's own top-level ones. */
private data class SpaceRooms(
    val bridged: Map<String, Set<RoomId>>,
    val own: List<OwnSpace>,
    /** The accounts of each messenger that has several, e.g. two Instagram profiles, each with its own space. */
    val accounts: Map<String, List<AccountSpace>> = emptyMap(),
    /** The spaces of each messenger's accounts, by network name, whose subspaces are the messenger's. */
    val networkSpaces: Map<String, List<RoomId>> = emptyMap(),
    /** The spaces directly in each space, e.g. the WhatsApp communities in an account's space. */
    val subspaces: Map<RoomId, List<Subspace>> = emptyMap(),
)

/**
 * A space in a tab's space, like a WhatsApp community or a Telegram folder of chats: one row in the tab's list,
 * which unfolds to its chats.
 *
 * @param roomIds the chats in it, also those in its own subspaces.
 */
data class Subspace(val roomId: RoomId, val name: String, val avatarUrl: String?, val roomIds: Set<RoomId>)

private data class AccountSpace(val spaceId: RoomId, val name: String, val roomIds: Set<RoomId>)

private data class OwnSpace(val roomId: RoomId, val name: String, val roomIds: Set<RoomId>)

/**
 * Splits the rooms by space, like the space bar of Telemat for the web: a tab per bridge's personal space, which every
 * mautrix bridge (Telegram, WhatsApp, Signal, Messenger...) fills with the rooms it bridges for the user, shown as the
 * messenger; a tab per top-level space of the user's own; and "Matrix", the rooms outside any space.
 */
@Inject
@SingleIn(SessionScope::class)
class InboxDataSource(
    roomListService: RoomListService,
    client: MatrixClient,
    coroutineDispatchers: CoroutineDispatchers,
    @SessionCoroutineScope
    sessionCoroutineScope: CoroutineScope,
    private val sessionStore: SessionStore,
    private val homeserverTokens: HomeserverTokens,
    private val knownInboxesStore: KnownInboxesStore,
) {
    private val sessionId = client.sessionId
    private val encryption = client.encryptionService

    init {
        // The SDK works out the spaces again only on a room update from the sync: on a cold start the ones from before
        // the rooms were loaded could stay until then, and the chat list had no messenger tabs. Worked out again as
        // the rooms come in.
        @OptIn(FlowPreview::class)
        roomListService.allRooms.summaries
            .map { it.size }
            .distinctUntilChanged()
            .debounce(SPACES_REFRESH_DEBOUNCE)
            .onEach { client.spaceService.refreshSpaceFilters() }
            .launchIn(sessionCoroutineScope)
    }

    private val allRoomList = roomListService.createRoomList(
        pageSize = ALL_ROOMS_PAGE_SIZE,
        source = RoomList.Source.All,
        coroutineScope = sessionCoroutineScope,
    )

    private val spaceRoomsFlow: Flow<SpaceRooms> = client.spaceService.spaceFiltersFlow
        .map { filters ->
            val descendantsBySpace = filters.associate { it.spaceRoom.roomId to it.descendants }
            val logins = filters.mapNotNull { filter ->
                val match = BRIDGE_SPACE_TOPIC.find(filter.spaceRoom.topic.orEmpty()) ?: return@mapNotNull null
                match.groupValues[1] to AccountSpace(
                    spaceId = filter.spaceRoom.roomId,
                    name = match.groupValues[2],
                    roomIds = descendantsBySpace.allDescendants(filter.spaceRoom.roomId),
                )
            }
            // One tab per messenger; several accounts on it, like two Instagram profiles, are picked under the tabs.
            val byNetwork = logins.groupBy(keySelector = { it.first }, valueTransform = { it.second })
            val bridged = byNetwork.mapValues { (_, accounts) -> accounts.flatMap { it.roomIds }.toSet() }
            val accounts = byNetwork.filterValues { it.size > 1 }
            val own = filters
                .filter { it.level == 0 && !BRIDGE_SPACE_TOPIC.containsMatchIn(it.spaceRoom.topic.orEmpty()) }
                .map { OwnSpace(it.spaceRoom.roomId, it.spaceRoom.displayName, descendantsBySpace.allDescendants(it.spaceRoom.roomId)) }
                .sortedBy { it.name.lowercase() }
            val spacesById = filters.associateBy { it.spaceRoom.roomId }
            val subspaces = descendantsBySpace.mapValues { (_, children) ->
                children.mapNotNull { child ->
                    spacesById[child]?.let { space ->
                        Subspace(space.spaceRoom.roomId, space.spaceRoom.displayName, space.spaceRoom.avatarUrl, descendantsBySpace.allDescendants(child))
                    }
                }.sortedBy { it.name.lowercase() }
            }.filterValues { it.isNotEmpty() }
            SpaceRooms(
                bridged = bridged,
                own = own,
                accounts = accounts,
                networkSpaces = byNetwork.mapValues { (_, accounts) -> accounts.map { it.spaceId } },
                subspaces = subspaces,
            )
        }
        .distinctUntilChanged()

    /** How each account is told apart, by its @username and photo, by its space: from the bridges, when there are several. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val profilesFlow: Flow<Map<RoomId, BridgeLogin>> = spaceRoomsFlow
        .map { rooms -> rooms.accounts.isNotEmpty() }
        .distinctUntilChanged()
        .mapLatest { hasAccounts -> if (hasAccounts) fetchProfiles() else emptyMap() }
        .onStart { emit(emptyMap()) }

    private val accountsRefresh = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The accounts connected on the messengers and how each is doing: now, every minute, and on [refreshAccounts]. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val bridgeAccountsFlow: Flow<BridgeAccounts> = accountsRefresh
        .onStart { emit(Unit) }
        .flatMapLatest {
            flow {
                while (true) {
                    emit(fetchAccounts())
                    delay(ACCOUNTS_REFRESH)
                }
            }
        }
        .shareIn(sessionCoroutineScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    fun refreshAccounts() {
        accountsRefresh.tryEmit(Unit)
    }

    private suspend fun fetchAccounts(): BridgeAccounts = coroutineScope {
        val session = sessionStore.getSession(sessionId.value) ?: return@coroutineScope BridgeAccounts.NONE
        val access = BridgeAccess(session.homeserverUrl, sessionId, homeserverTokens, encryption)
        val api = BridgeApi(access)
        val logins = api.bridges().map { (bridge, name) -> async { name to runCatching { api.logins(bridge) }.getOrDefault(emptyList()) } }
            .awaitAll()
            .groupBy({ it.first }, { it.second })
            .mapValues { it.value.flatten() }
            .filterValues { it.isNotEmpty() }
        BridgeAccounts(access, logins)
    }

    private suspend fun fetchProfiles(): Map<RoomId, BridgeLogin> {
        val session = sessionStore.getSession(sessionId.value) ?: return emptyMap()
        val api = BridgeApi(BridgeAccess(session.homeserverUrl, sessionId, homeserverTokens))
        return api.bridges().flatMap { (bridge, _) -> runCatching { api.logins(bridge) }.getOrDefault(emptyList()) }
            .mapNotNull { login -> login.spaceRoom?.let { space -> RoomId(space) to login } }
            .toMap()
    }

    private val loadedInboxesFlow: Flow<Inboxes> = combine(
        spaceRoomsFlow,
        allRoomList.summaries,
        profilesFlow,
        client.telemat.people.groups,
        client.telemat.settings.calm.map { it.isFocused }.distinctUntilChanged(),
    ) { spaceRooms, rooms, profiles, people, isFocused ->
        fun List<RoomSummary>.countUnread(isInInbox: (RoomId) -> Boolean) = countUnread(people, isInInbox)
        if (rooms.isEmpty()) return@combine Inboxes.NONE.copy(isLoading = true)
        // The chats with the bridges' bots have a tab of their own, like the Bots space on the web, and leave the others.
        val botRoomIds = rooms.filter { it.isBridgeBotChat() }.map { it.roomId }.toSet()
        val bridgedRoomIds = spaceRooms.bridged.withRoomsOfBridgeUsers(rooms).mapValues { (_, ids) -> ids - botRoomIds }
        if (bridgedRoomIds.isEmpty() && spaceRooms.own.isEmpty()) return@combine Inboxes.NONE
        val allBridgedRoomIds = bridgedRoomIds.values.flatten().toSet()
        val inAnySpace = allBridgedRoomIds + spaceRooms.own.flatMap { it.roomIds } + botRoomIds
        // Like in Telegram, a bridged chat without any message, e.g. a Messenger message request with no history,
        // isn't listed until a message comes: it would show the bridge adding the user, from when it was bridged.
        val everyChat = rooms.filterNot { it.info.isSpace || (it.roomId in allBridgedRoomIds && it.hasNoMessages()) }
        // While the user focuses, only the favourites, with the other chats of their people.
        val chatRooms = if (isFocused) {
            val favorites = rooms.filter { it.info.isFavorite }.flatMap { people[it.roomId] ?: listOf(it.roomId) }.toSet()
            everyChat.filter { it.roomId in favorites }
        } else {
            everyChat
        }
        val networks = bridgedRoomIds.keys.sorted()
        val chatRoomIdSet = chatRooms.map { it.roomId }.toSet()
        // A tab's subspaces with chats in them; their chats leave the tab's own list for theirs.
        val tabSubspaces = buildMap<Inbox, List<Subspace>> {
            fun subspacesOf(roots: List<RoomId>) = roots.flatMap { spaceRooms.subspaces[it].orEmpty() }
                .filter { subspace -> subspace.roomIds.any { it in chatRoomIdSet } }
            networks.forEach { network -> put(Inbox.Network(network), subspacesOf(spaceRooms.networkSpaces[network].orEmpty())) }
            spaceRooms.own.forEach { space -> put(Inbox.Space(space.roomId.value), subspacesOf(listOf(space.roomId))) }
            spaceRooms.accounts.forEach { (network, accounts) ->
                accounts.forEach { account -> put(Inbox.Account(network, account.spaceId.value), subspacesOf(listOf(account.spaceId))) }
            }
        }.filterValues { it.isNotEmpty() }
        fun RoomListFilter.Identifiers.withoutSubspaces(inbox: Inbox): RoomListFilter.Identifiers {
            val inSubspaces = tabSubspaces[inbox]?.flatMap { it.roomIds }?.toSet() ?: return this
            return RoomListFilter.Identifiers(values.filterNot { it in inSubspaces })
        }
        fun ownAccount(index: Int, account: AccountSpace) =
            OwnAccount(number = index + 1, photo = profiles[account.spaceId]?.avatar, handle = profiles[account.spaceId]?.handle)
        val ownAccounts = spaceRooms.accounts.values
            .flatMap { accounts ->
                accounts.flatMapIndexed { index, account -> account.roomIds.map { it to ownAccount(index, account) } }
            }
            .toMap()
        // For the open chat, which says which account it's from.
        client.telemat.ownAccounts.value = ownAccounts
        Inboxes(
            summaries = buildList {
                add(InboxSummary(Inbox.All, chatRooms.countUnread { true }))
                add(InboxSummary(Inbox.Matrix, chatRooms.countUnread { it !in inAnySpace }))
                networks.forEach { network ->
                    val roomIds = bridgedRoomIds.getValue(network)
                    add(InboxSummary(Inbox.Network(network), chatRooms.countUnread { it in roomIds }))
                }
                spaceRooms.own.forEach { space ->
                    add(InboxSummary(Inbox.Space(space.roomId.value), chatRooms.countUnread { it in space.roomIds }, label = space.name))
                }
                if (botRoomIds.isNotEmpty()) add(InboxSummary(Inbox.Bots, chatRooms.countUnread { it in botRoomIds }))
            },
            filters = buildMap {
                // Sorted, so the filter only changes when the rooms in the inbox change.
                put(Inbox.All, RoomListFilter.Identifiers(chatRooms.map { it.roomId }.sortedBy { it.value }))
                put(Inbox.Matrix, RoomListFilter.Identifiers(chatRooms.map { it.roomId }.filterNot { it in inAnySpace }.sortedBy { it.value }))
                val chatRoomIds = chatRooms.map { it.roomId }.toSet()
                networks.forEach { network ->
                    val inbox = Inbox.Network(network)
                    put(inbox, RoomListFilter.Identifiers(bridgedRoomIds.getValue(network).filter { it in chatRoomIds }.sortedBy { it.value }).withoutSubspaces(inbox))
                }
                spaceRooms.own.forEach { space ->
                    val inbox = Inbox.Space(space.roomId.value)
                    put(inbox, RoomListFilter.Identifiers(space.roomIds.filter { it in chatRoomIds }.sortedBy { it.value }).withoutSubspaces(inbox))
                }
                spaceRooms.accounts.forEach { (network, accounts) ->
                    accounts.forEach { account ->
                        val inbox = Inbox.Account(network, account.spaceId.value)
                        put(
                            inbox,
                            RoomListFilter.Identifiers(account.roomIds.filter { it in chatRoomIds && it !in botRoomIds }.sortedBy { it.value })
                                .withoutSubspaces(inbox),
                        )
                    }
                }
                put(Inbox.Bots, RoomListFilter.Identifiers(botRoomIds.filter { it in chatRoomIds }.sortedBy { it.value }))
            },
            roomInboxes = RoomInboxes(
                bridged = networks
                    .flatMap { network -> bridgedRoomIds.getValue(network).map { it to Inbox.Network(network) } }
                    .toMap()
                    .toImmutableMap(),
                accounts = ownAccounts.toImmutableMap(),
            ),
            accounts = spaceRooms.accounts.mapValues { (network, accounts) ->
                accounts.mapIndexed { index, account ->
                    InboxSummary(
                        inbox = Inbox.Account(network, account.spaceId.value),
                        unreadChats = chatRooms.countUnread { it in account.roomIds },
                        label = profiles[account.spaceId]?.handle ?: account.name.ifEmpty { "Account ${index + 1}" },
                        account = ownAccount(index, account),
                    )
                }
            },
            subspaces = tabSubspaces,
        )
    }
        .flowOn(coroutineDispatchers.computation)
        .distinctUntilChanged()

    /**
     * The inboxes, from the start: the tabs of the last time until the rooms and spaces are loaded, which takes some
     * seconds on a cold start, so that the tabs neither come late nor one by one.
     */
    val inboxesFlow: StateFlow<Inboxes> = run {
        val known = knownInboxesStore.get(sessionId)
        val isSettled = flow {
            emit(false)
            delay(INBOXES_SETTLE_TIME)
            emit(true)
        }
        combine(loadedInboxesFlow, isSettled) { loaded, settled ->
            if (settled && !loaded.isLoading) loaded.also { knownInboxesStore.set(sessionId, it.summaries) } else loaded.withKnown(known)
        }
            .distinctUntilChanged()
            .flowOn(coroutineDispatchers.computation)
            .stateIn(sessionCoroutineScope, SharingStarted.Lazily, Inboxes.NONE.withKnown(known))
    }

    /** With the tabs of the last time that aren't loaded yet, at their places. */
    private fun Inboxes.withKnown(known: List<InboxSummary>?): Inboxes {
        val loadedInboxes = summaries.map { it.inbox }
        val missing = known.orEmpty().filterNot { it.inbox in loadedInboxes }
        return copy(
            summaries = if (missing.isEmpty()) {
                summaries
            } else {
                val newOnes = summaries.filterNot { summary -> known.orEmpty().any { it.inbox == summary.inbox } }
                known.orEmpty().map { tab -> summaries.find { it.inbox == tab.inbox } ?: tab } + newOnes
            },
            // No tabs yet, but there may be.
            isLoading = summaries.isEmpty() && known == null,
        )
    }

    /** Every room, in the room list's order: for the first chats of a tab before its own list has loaded. */
    val allRoomsFlow: Flow<List<RoomSummary>> = allRoomList.summaries

    /** When the most recent message of any room was sent. */
    val lastMessageTimestampFlow: Flow<Long?> = allRoomList.summaries
        .map { rooms -> rooms.maxOfOrNull { it.latestEventTimestamp ?: 0L }?.takeIf { it > 0 } }
        .flowOn(coroutineDispatchers.computation)
        .distinctUntilChanged()

    /**
     * Adds the rooms the bridges' spaces don't list yet, by their creator or members: right after signing in, the spaces
     * come later than their rooms, which looked like Matrix rooms until then. A network with several accounts can't
     * tell which account a room is of, so its rooms wait for the spaces.
     */
    private fun Map<String, Set<RoomId>>.withRoomsOfBridgeUsers(rooms: List<RoomSummary>): Map<String, Set<RoomId>> {
        val inSpaces = values.flatten().toSet()
        val result = mapValues { it.value.toMutableSet() }.toMutableMap()
        for (room in rooms) {
            if (room.info.isSpace || room.roomId in inSpaces) continue
            // The bridge's bot creates its portals; a chat without a name also shows who's in it.
            val bridge = (room.info.creators + room.info.heroes.map { it.userId })
                .firstNotNullOfOrNull { BRIDGE_USER.find(it.value)?.groupValues?.get(1) }
                ?: continue
            val network = NETWORK_BY_BRIDGE.getValue(bridge)
            val inboxes = keys.filter { it == network || it.startsWith("$network · ") }
            val inbox = when (inboxes.size) {
                0 -> network
                1 -> inboxes.single()
                else -> continue
            }
            result.getOrPut(inbox) { mutableSetOf() }.add(room.roomId)
        }
        return result
    }

    /**
     * The rooms in a space and in the spaces nested in it: the bridge puts the topics of a Telegram forum
     * in a space of their own, inside the bridge's personal space.
     */
    private fun Map<RoomId, List<RoomId>>.allDescendants(spaceId: RoomId): Set<RoomId> {
        val result = mutableSetOf<RoomId>()
        val toVisit = ArrayDeque(listOf(spaceId))
        while (toVisit.isNotEmpty()) {
            get(toVisit.removeFirst())?.forEach { roomId ->
                if (result.add(roomId)) toVisit.add(roomId)
            }
        }
        return result
    }

    /** The unread chats; those with the same person, who has one row, count once. */
    private fun List<RoomSummary>.countUnread(people: Map<RoomId, List<RoomId>>, isInInbox: (RoomId) -> Boolean): Int = filter { room ->
        isInInbox(room.roomId) &&
            !room.info.isLowPriority &&
            (room.info.numUnreadNotifications > 0 || room.info.isMarkedUnread)
    }
        .distinctBy { people[it.roomId]?.first() ?: it.roomId }
        .size

    /** A chat where the only other member is a bridge's bot; the bridged chats have the people of the chat too. */
    private fun RoomSummary.isBridgeBotChat(): Boolean =
        info.joinedMembersCount <= 2 && info.heroes.size == 1 && BRIDGE_BOT.containsMatchIn(info.heroes.single().userId.value)

    private fun RoomSummary.hasNoMessages(): Boolean = when (val latest = latestEvent) {
        LatestEventValue.None -> true
        is LatestEventValue.Remote -> (latest.content as? RoomMembershipContent)?.userId == sessionId
        is LatestEventValue.Local, is LatestEventValue.RoomInvite -> false
    }
}
