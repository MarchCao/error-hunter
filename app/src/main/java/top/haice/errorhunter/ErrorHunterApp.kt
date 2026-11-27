package top.haice.errorhunter

import android.app.Application

class ErrorHunterApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
