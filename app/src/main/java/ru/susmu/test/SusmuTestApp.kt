package ru.susmu.test

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
import ru.susmu.test.di.appModules

/**
 * Точка входа приложения ЮУГМУ Тест с инициализацией Koin DI и PDFBox.
 */
class SusmuTestApp : Application() {

    override fun onCreate() {
        super.onCreate()
        runCatching {
            PDFBoxResourceLoader.init(applicationContext)
        }
        startKoin {
            androidLogger(if (BuildConfig.DEBUG) Level.INFO else Level.ERROR)
            androidContext(this@SusmuTestApp)
            workManagerFactory()
            modules(appModules)
        }
    }
}
