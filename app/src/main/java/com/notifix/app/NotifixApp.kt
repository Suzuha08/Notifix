package com.notifix.app

import android.app.Application
import com.notifix.app.data.NotifixRepository
import com.notifix.app.util.SystemUiActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NotifixApp : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var repository: NotifixRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = NotifixRepository(this)
        SystemUiActions.ensureChannels(this)
        applicationScope.launch {
            repository.initializeAnipFromCache()
        }
    }
}
