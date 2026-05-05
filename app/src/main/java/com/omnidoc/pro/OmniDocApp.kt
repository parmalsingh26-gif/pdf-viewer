package com.omnidoc.pro

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.os.StrictMode
import android.util.Log
import androidx.multidex.MultiDexApplication
import dagger.hilt.android.HiltAndroidApp

/**
 * OmniDoc Pro Application — bulletproof lifecycle.
 *
 * Key features:
 * 1. Global uncaught exception handler — logs & recovers instead of crashing silently
 * 2. Memory trim callback — clears caches when system is low on memory
 * 3. MultiDex — required for Apache POI (65K+ methods)
 */
@HiltAndroidApp
class OmniDocApp : MultiDexApplication() {

    override fun onCreate() {
        super.onCreate()
        
        // Initialize PDFBox advanced engine
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(this)

        // ── Global crash handler: log the error instead of silent ANR ────────
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                Log.e("OmniDoc", "FATAL CRASH on thread ${thread.name}", throwable)
                // Clear any cached files that might be corrupted
                try {
                    val cacheDir = java.io.File(cacheDir, "omnidoc")
                    cacheDir.listFiles()?.forEach { it.delete() }
                } catch (_: Exception) {}
            } catch (_: Exception) {}
            // Pass to default handler (shows system crash dialog)
            defaultHandler?.uncaughtException(thread, throwable)
        }

        // ── Memory pressure callback ─────────────────────────────────────────
        registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
                    // System is getting low on memory — clear old caches
                    try {
                        val cacheDir = java.io.File(cacheDir, "omnidoc")
                        val cutoff = System.currentTimeMillis() - 3600_000L // older than 1 hour
                        cacheDir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
                    } catch (_: Exception) {}
                    // Force a GC to reclaim memory
                    System.gc()
                }
            }
            override fun onConfigurationChanged(newConfig: Configuration) {}
            override fun onLowMemory() {
                try {
                    val cacheDir = java.io.File(cacheDir, "omnidoc")
                    cacheDir.listFiles()?.forEach { it.delete() }
                } catch (_: Exception) {}
                System.gc()
            }
        })
    }
}
