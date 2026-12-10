package com.streamology.ott.app

import android.app.Application
import android.content.Context
import com.streamology.ott.client.ClientConfig
import com.streamology.ott.client.Features
import com.streamology.ott.client.HomeRepository
import com.streamology.ott.client.StreamologyClient
import com.streamology.ott.config.BrandConfig

/** Holds the viewer session and the API client. The client's token provider reads the session. */
class OttApp : Application() {
    lateinit var session: SessionStore
        private set
    lateinit var client: StreamologyClient
        private set
    lateinit var home: HomeRepository
        private set

    override fun onCreate() {
        super.onCreate()
        session = SessionStore(this)
        client = StreamologyClient(
            ClientConfig(
                baseUrl = BrandConfig.BASE_URL,
                tokenProvider = { session.token },
                timeoutSeconds = BrandConfig.TIMEOUT_SECONDS.toLong(),
            ),
        )
        home = HomeRepository(
            client,
            Features(BrandConfig.LIVE_STREAMS, BrandConfig.CLIPS, BrandConfig.MEDIA_FILES, BrandConfig.TAG_RAILS),
        )
    }
}

val Context.ott: OttApp get() = applicationContext as OttApp
