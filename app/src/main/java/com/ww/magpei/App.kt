package com.ww.magpei

import android.app.Application
import android.content.Intent
import android.util.Log
import kotlin.system.exitProcess

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val i = Intent(this, CrashActivity::class.java)
                i.putExtra("trace", Log.getStackTraceString(e))
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                startActivity(i)
                android.os.Process.killProcess(android.os.Process.myPid())
                exitProcess(10)
            } catch (_: Throwable) {
                prev?.uncaughtException(t, e)
            }
        }
        C.init(this)
        try { Store.init(this) } catch (_: Throwable) {}
        try { Api.use(Store.current()) } catch (_: Throwable) {}
    }
}
