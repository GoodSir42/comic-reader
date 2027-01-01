package eu.kutscheid.comicreader

import android.app.Application
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.koin.android.ext.koin.androidContext
import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.KoinApplication
import org.koin.core.annotation.Module
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single
import org.koin.plugin.module.dsl.startKoin

@KoinApplication(modules = [AppModule::class])
class ComicReaderApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin<ComicReaderApplication> {
            androidContext(this@ComicReaderApplication)
        }
    }
}

/** Everything else is found by its annotation. */
@Module
@ComponentScan("eu.kutscheid.comicreader")
class AppModule {
    /** For files, decoding and anything else that blocks. Tests pass their own. */
    @Single
    @Named("IODispatcher")
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO
}
