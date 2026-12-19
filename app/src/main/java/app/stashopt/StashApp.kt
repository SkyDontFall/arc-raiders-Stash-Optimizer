package app.stashopt

import android.app.Application
import app.stashopt.data.Repository
import app.stashopt.security.KeyVault
import app.stashopt.work.Jobs

class StashApp : Application() {
    lateinit var repo: Repository
        private set

    override fun onCreate() {
        super.onCreate()
        repo = Repository(this, KeyVault(this))
        Jobs.scheduleWeeklyRefresh(this)
    }
}

val android.content.Context.repo: Repository get() = (applicationContext as StashApp).repo
