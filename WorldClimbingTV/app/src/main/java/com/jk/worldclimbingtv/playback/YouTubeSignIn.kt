package com.jk.worldclimbingtv.playback

import com.liskovsoft.mediaserviceinterfaces.oauth.Account
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import com.liskovsoft.youtubeapi.service.YouTubeSignInService
import io.reactivex.disposables.Disposable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Optional YouTube sign-in through SmartTube's engine, the way the YouTube TV app does it: the TV
 * shows a code and the viewer approves it on a phone at yt.be/activate (no password on the TV).
 *
 * Signed in, the engine sends the account with its TV clients' player requests. YouTube then
 * judges the account and not only the network, which gets past "Sign in to confirm you're not a
 * bot" on networks (VPN servers especially) that it won't serve anonymously. The engine keeps the
 * account's refresh token in its own preferences on the TV; nothing else is sent anywhere.
 */
object YouTubeSignIn {

    sealed class State {
        object SignedOut : State()
        /** Asking YouTube for a code. */
        object Starting : State()
        /** Waiting for the viewer to enter [code] at [ACTIVATE_URL] (or scan [qrUrl]). */
        class WaitingForCode(val code: String) : State()
        class SignedIn(val name: String?, val email: String?) : State()
        class Failed(val message: String) : State()
    }

    /** What the viewer types on the phone (SmartTube's choice: no age gate, no search history). */
    const val ACTIVATE_URL = "yt.be/activate"
    private const val QR_ACTIVATE_URL = "https://youtube.com/qr/activate/"

    /** The QR code's address: the activation page with [code] already filled in. */
    fun qrUrl(code: String): String = QR_ACTIVATE_URL + code.trim().replace(" ", "-")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<State>(State.SignedOut)
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile
    private var signIn: Disposable? = null

    /**
     * App start, after the engine's preferences: creates the engine's sign-in service, which loads
     * the saved account on a background thread, so the first video already goes out signed in.
     */
    fun init() {
        runCatching { YouTubeSignInService.instance() }
    }

    val isSignedIn: Boolean get() = account() != null

    private fun account(): Account? =
        runCatching { YouTubeSignInService.instance().selectedAccount }.getOrNull()

    /** Re-reads the saved account into [state], unless a sign-in is under way. */
    fun refresh() {
        if (signIn != null) return
        _state.value = account()?.let { State.SignedIn(it.name, it.email) } ?: State.SignedOut
    }

    /** Gets a code from YouTube, then waits (up to about 10 minutes) for it to be approved. */
    fun start() {
        signIn?.dispose()
        _state.value = State.Starting
        signIn = runCatching {
            // The engine fetches on its own thread and calls back on the main thread.
            YouTubeSignInService.instance().signInObserve().subscribe(
                { code -> _state.value = State.WaitingForCode(code) },
                { e ->
                    signIn = null
                    _state.value = State.Failed(
                        if (e.message?.contains("Refresh token is empty") == true)
                            "The code wasn't approved in time. Try again for a new one."
                        else
                            "YouTube didn't answer. Check the connection and try again."
                    )
                },
                {
                    signIn = null
                    // The next video is fetched again, signed in.
                    runCatching { YouTubeServiceManager.instance().invalidateFormatCache() }
                    refresh()
                },
            )
        }.onFailure {
            _state.value = State.Failed("Sign-in isn't available right now. Try again.")
        }.getOrNull()
    }

    /** Stops waiting for the code (Back or Cancel on the sign-in panel). */
    fun cancel() {
        signIn?.dispose()
        signIn = null
        refresh()
    }

    /** Forgets the account on this TV. The engine resets its client and visitor data with it. */
    fun signOut() {
        cancel()
        _state.value = State.SignedOut
        scope.launch {
            runCatching {
                val service = YouTubeSignInService.instance()
                service.selectedAccount?.let { service.removeAccount(it) }
                YouTubeServiceManager.instance().invalidateFormatCache()
            }
            refresh()
        }
    }
}
