package com.gregmking.refrain

import android.app.Application
import com.gregmking.refrain.library.LibraryRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class RefrainApplication : Application() {
    @Inject lateinit var library: LibraryRepository

    override fun onCreate() {
        super.onCreate()
        library.start()
        AppShortcuts.publish(this)
    }
}
