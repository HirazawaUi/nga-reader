package com.ngareader

import android.app.Application
import com.ngareader.di.DefaultAppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NgaReaderApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val container by lazy { DefaultAppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch { container.restore() }
    }
}
