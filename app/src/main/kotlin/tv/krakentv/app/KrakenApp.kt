package tv.krakentv.app

import android.app.Application
import android.content.Context
import okhttp3.OkHttpClient
import tv.krakentv.app.data.AppDatabase
import tv.krakentv.app.data.SecretBox
import tv.krakentv.app.data.SourceRepository
import java.util.concurrent.TimeUnit

class KrakenApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** The few long-lived objects of the app, created once. Small enough that no DI library is needed yet. */
class AppContainer(context: Context) {
    private val database = AppDatabase.create(context)

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS) // a big playlist can take a while, but each read must make progress
        .build()

    val repository = SourceRepository(database, SecretBox(), http, context.cacheDir)
}
