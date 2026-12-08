package id.lyytzy.lcam

import android.app.Application
import androidx.work.Configuration

class LcamApplication : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setMinimumLoggingLevel(android.util.Log.INFO).build()
}
