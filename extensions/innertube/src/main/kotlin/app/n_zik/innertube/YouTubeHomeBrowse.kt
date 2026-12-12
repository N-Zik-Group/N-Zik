package app.n_zik.innertube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

import app.n_zik.innertube.models.BrowseResponse

internal data class HomeBrowseScope(
    val transport: InnerTube,
    val session: InnerTube.SessionSnapshot,
    val setLogin: Boolean,
    val generation: Long = Innertube.browseSessionGeneration.value,
) {
    fun current(): Boolean = generation == Innertube.browseSessionGeneration.value &&
        transport === Innertube.innerTubeX && transport.sessionSnapshot() == session &&
        (!setLogin || session.useLoginForBrowse)

    suspend fun <T> read(permitted: () -> Boolean = { true }, block: suspend (InnerTube) -> T): T =
        readYouTubeSession(session, setLogin, "en", { current() && permitted() }, block)
}

/** Binds public requests to one transport and rejects stale results even after an account round trip. */
internal suspend fun <T> Innertube.readCatalogueSession(
    hl: String? = null,
    login: (InnerTube.SessionSnapshot) -> Boolean = { it.useLoginForBrowse },
    permitted: () -> Boolean = { true },
    block: suspend (InnerTube, Boolean) -> T,
): T {
    val generation = browseSessionGeneration.value
    val source = innerTubeX
    val session = source.sessionSnapshot()
    val authenticated = login(session) && source.hasSapCookieAuth(session)
    return readYouTubeSession(session, authenticated, hl ?: session.locale.hl, {
        generation == browseSessionGeneration.value && source === innerTubeX &&
            session == source.sessionSnapshot() && permitted()
    }) { block(it, authenticated) }
}

internal suspend fun <T> readYouTubeSession(
    session: InnerTube.SessionSnapshot,
    setLogin: Boolean,
    hl: String,
    permitted: () -> Boolean,
    block: suspend (InnerTube) -> T,
): T {
    val context = currentCoroutineContext()
    fun allowed() = context.isActive && permitted()
    check(allowed())
    val route = if (setLogin) YouTubeRoute(session.authUser, session.delegatedSessionId) else null
    val client = Innertube.transport.guardedClient(::allowed, mutation = false, route = route)
    val isolated = InnerTube(client)
    return try {
        isolated.locale = session.locale.copy(hl = hl)
        isolated.regionOverrideActive = session.regionOverrideActive
        isolated.replaceSession(
            cookie = session.cookie.takeIf { setLogin },
            visitorData = session.visitorData,
            dataSyncId = session.dataSyncId.takeIf { setLogin },
            authUser = session.authUser.takeIf { setLogin } ?: "0",
            useLoginForBrowse = setLogin,
            delegatedSessionId = session.delegatedSessionId.takeIf { setLogin },
        )
        check(allowed())
        block(isolated).also { check(allowed()) }
    } finally {
        isolated.close()
        client.close()
    }
}

internal suspend fun captureYouTubeHomeBrowseScope(innertube: Innertube, setLogin: Boolean): HomeBrowseScope {
    val generation = innertube.browseSessionGeneration.value
    val transport = innertube.innerTubeX
    val before = transport.sessionSnapshot()
    innertube.ensureVisitorData()
    val session = transport.sessionSnapshot()
    check(before.copy(visitorData = session.visitorData, generation = session.generation) == session)
    val authenticated = setLogin && session.useLoginForBrowse && transport.hasSapCookieAuth(session)
    return HomeBrowseScope(transport, session, authenticated, generation).also {
        check(it.current())
    }
}

internal suspend fun browseYouTubeHomePage(scope: HomeBrowseScope, continuation: String?): BrowseResponse =
    scope.read { isolated ->
        isolated.browse(
            client = YouTubeClient.WEB_REMIX,
            browseId = "FEmusic_home".takeIf { continuation == null },
            continuation = continuation,
            setLogin = scope.setLogin,
        ).requireSuccess("Home").innertubeBody<BrowseResponse>().also { page ->
            check(!scope.setLogin || page.responseContext?.loggedOut != true) { "YouTube Home session expired" }
        }
    }
