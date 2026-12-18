package app.opengrab

import android.app.Application
import android.content.Context
import app.opengrab.data.DownloadRepository
import app.opengrab.data.OpenGrabDb
import app.opengrab.data.Prefs
import app.opengrab.net.ApiClient
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder

class AppContainer(context: Context) {
    val db: OpenGrabDb = OpenGrabDb(context)
    val prefs: Prefs = Prefs(context)
    val api: ApiClient = ApiClient()
    val repository: DownloadRepository = DownloadRepository(context, db)
}

class OpenGrabApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()
}
