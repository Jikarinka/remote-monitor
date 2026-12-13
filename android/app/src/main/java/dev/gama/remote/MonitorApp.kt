// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.app.Application

class MonitorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DebugLog.installCrashHandler(this)
        DebugLog.log(this, "App", "Application dimulai")
    }
}
