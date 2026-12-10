package live.streamology.ott.tv

import android.app.Application
import live.streamology.ott.sdk.StreamologyClient
import live.streamology.ott.sdk.TokenProvider

/** Process-wide singletons: the viewer session store and the API client. */
class OttApplication : Application() {
    lateinit var session: SessionStore
        private set
    lateinit var client: StreamologyClient
        private set

    override fun onCreate() {
        super.onCreate()
        session = SessionStore(this)
        // The provider returns the viewer's proxy credential only; the Console app token never ships in the app.
        client = StreamologyClient(
            baseUrl = BrandConfig.BASE_URL,
            tokenProvider = TokenProvider { session.token() },
            timeoutSeconds = BrandConfig.TIMEOUT_SECONDS,
        )
    }
}
