package com.gregmking.tune

import android.app.Application
import com.gregmking.tune.library.LibraryRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TuneApplication : Application() {
    @Inject lateinit var library: LibraryRepository

    override fun onCreate() {
        super.onCreate()
        library.start()
    }
}
