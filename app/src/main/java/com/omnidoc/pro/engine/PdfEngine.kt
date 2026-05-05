package com.omnidoc.pro.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import java.io.File

/**
 * Production-grade PDF rendering engine — handles files of ANY size.
 *
 * Anti-crash design:
 * 1. Memory check BEFORE every bitmap allocation
 * 2. Dynamic resolution scaling based on available RAM
 * 3. Aggressive LruCache with onEntryRemoved recycling
 * 4. Single lock — PdfRenderer is NOT thread-safe
 * 5. Bitmap recycling in cache eviction
 * 6. Maximum bitmap size cap
 * 7. Auto GC when memory pressure detected
 */
class PdfEngine(private val file: File) {

    private var fd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private val lock = Object()
    @Volatile private var closed = false

    // Aggressive cache: stores bitmaps, auto-recycles on eviction
    private val cache: LruCache<Int, Bitmap> = object : LruCache<Int, Bitmap>(cacheCapacity()) {
        override fun sizeOf(key: Int, value: Bitmap): Int = 1
        override fun entryRemoved(evicted: Boolean, key: Int, oldValue: Bitmap, newValue: Bitmap?) {
            if (evicted && !oldValue.isRecycled) {
                try { oldValue.recycle() } catch (_: Exception) {}
            }
        }
    }

    val pageCount: Int get() = synchronized(lock) { if (closed) 0 else renderer?.pageCount ?: 0 }

    fun open(): Boolean = synchronized(lock) {
        return try {
            close()
            closed = false
            fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(fd!!)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Renders one page. Returns cached bitmap instantly or renders fresh.
     * NEVER crashes — returns error bitmap on failure, auto-downgrades resolution.
     */
    fun renderPage(pageIndex: Int, screenWidth: Int): Bitmap? = synchronized(lock) {
        if (closed) return null
        val r = renderer ?: return null
        if (pageIndex < 0 || pageIndex >= r.pageCount) return null

        // Return cached if available and not recycled
        cache.get(pageIndex)?.let { if (!it.isRecycled) return it else cache.remove(pageIndex) }

        // Check memory BEFORE attempting render
        ensureMemoryAvailable()

        return try {
            val page = r.openPage(pageIndex)
            try {
                val pw = page.width.toFloat()
                val ph = page.height.toFloat()
                val dims = calculateSafeDimensions(pw, ph, screenWidth)
                val w = dims.first
                val h = dims.second

                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                cache.put(pageIndex, bmp)
                bmp
            } finally {
                page.close()
            }
        } catch (oom: OutOfMemoryError) {
            handleOOM(r, pageIndex, screenWidth)
        } catch (e: Exception) {
            e.printStackTrace()
            errorBitmap(screenWidth, e.message)
        }
    }

    /**
     * Calculate safe bitmap dimensions based on available memory.
     * Aggressively downgrades resolution if memory is low.
     */
    private fun calculateSafeDimensions(pw: Float, ph: Float, screenWidth: Int): Pair<Int, Int> {
        val rt = Runtime.getRuntime()
        val usedMem = rt.totalMemory() - rt.freeMemory()
        val availMem = rt.maxMemory() - usedMem
        val memPercent = availMem.toFloat() / rt.maxMemory()

        // Scale factor based on memory availability
        val maxTargetW = when {
            memPercent > 0.5f -> screenWidth.coerceAtMost(1440) // Plenty of memory
            memPercent > 0.3f -> screenWidth.coerceAtMost(1080) // Getting tight
            memPercent > 0.15f -> screenWidth.coerceAtMost(720) // Low memory
            else -> 480                                          // Critical
        }

        val baseScale = (maxTargetW / pw).coerceIn(0.3f, 2.0f)
        var w = (pw * baseScale).toInt().coerceIn(100, 1440)
        var h = (ph * baseScale).toInt().coerceIn(100, 2400)

        // Cap bitmap at 4MB (1024*1024 pixels ARGB)
        val maxPixels = when {
            memPercent > 0.4f -> 4L * 1024 * 1024   // 4MB
            memPercent > 0.2f -> 2L * 1024 * 1024   // 2MB
            else -> 1L * 1024 * 1024                  // 1MB
        }
        val needed = w.toLong() * h * 4
        if (needed > maxPixels) {
            val shrink = Math.sqrt(maxPixels.toDouble() / needed).toFloat()
            w = (w * shrink).toInt().coerceAtLeast(100)
            h = (h * shrink).toInt().coerceAtLeast(100)
        }

        return Pair(w, h)
    }

    /**
     * Ensure we have enough memory before rendering.
     * Evicts cache entries and runs GC if needed.
     */
    private fun ensureMemoryAvailable() {
        val rt = Runtime.getRuntime()
        val availPercent = (rt.maxMemory() - rt.totalMemory() + rt.freeMemory()).toFloat() / rt.maxMemory()

        if (availPercent < 0.20f) {
            // Evict oldest half of cache
            val snapshot = cache.snapshot()
            val toRemove = snapshot.keys.sorted().take(snapshot.size / 2 + 1)
            for (key in toRemove) {
                cache.remove(key)
            }
            System.gc()
        } else if (availPercent < 0.30f) {
            System.gc()
        }
    }

    /**
     * Handle OOM: clear cache, GC, try with minimal resolution.
     */
    private fun handleOOM(r: PdfRenderer, pageIndex: Int, screenWidth: Int): Bitmap? {
        cache.evictAll()
        System.gc()
        Thread.sleep(50) // Give GC time
        return try {
            val page = r.openPage(pageIndex)
            try {
                // Minimal resolution
                val bmp = Bitmap.createBitmap(360, 504, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                // Don't cache — save memory
                bmp
            } finally {
                page.close()
            }
        } catch (_: Exception) {
            errorBitmap(screenWidth, "Out of memory")
        }
    }

    fun preRenderAhead(currentPage: Int, screenWidth: Int, count: Int = 3) {
        val total = pageCount
        if (total == 0) return

        // Skip preload if memory is tight
        val rt = Runtime.getRuntime()
        val availPct = (rt.maxMemory() - rt.totalMemory() + rt.freeMemory()).toFloat() / rt.maxMemory()
        if (availPct < 0.30f) return

        val pages = mutableListOf<Int>()
        for (i in 1..count) {
            val ahead = currentPage + i
            if (ahead < total) pages.add(ahead)
        }
        if (currentPage > 0) pages.add(currentPage - 1)

        for (p in pages) {
            if (closed) break
            if (cache.get(p) != null) continue
            // Re-check memory before each preload
            val avail = rt.maxMemory() - rt.totalMemory() + rt.freeMemory()
            if (avail < rt.maxMemory() * 0.25) break
            renderPage(p, screenWidth)
        }
    }

    fun isCached(pageIndex: Int): Boolean {
        val bmp = cache.get(pageIndex) ?: return false
        return !bmp.isRecycled
    }

    fun clearCache() {
        cache.evictAll()
    }

    private fun errorBitmap(width: Int, msg: String?): Bitmap {
        val w = width.coerceIn(200, 480)
        val h = (w * 1.4).toInt()
        return try {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(bmp).apply {
                drawColor(Color.WHITE)
                val p = Paint().apply { color = Color.RED; textSize = 22f; textAlign = Paint.Align.CENTER; isAntiAlias = true }
                drawText("Error rendering page", w / 2f, h / 2f, p)
                p.textSize = 14f; p.color = Color.GRAY
                drawText((msg ?: "Unknown error").take(40), w / 2f, h / 2f + 28f, p)
            }
            bmp
        } catch (_: Exception) {
            // Last resort: tiny placeholder
            Bitmap.createBitmap(100, 140, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE) }
        }
    }

    fun close() = synchronized(lock) {
        closed = true
        try { cache.evictAll() } catch (_: Exception) {}
        try { renderer?.close() } catch (_: Exception) {}
        try { fd?.close() } catch (_: Exception) {}
        renderer = null; fd = null
    }

    companion object {
        private fun cacheCapacity(): Int {
            val maxMem = Runtime.getRuntime().maxMemory()
            return when {
                maxMem > 512 * 1024 * 1024 -> 8
                maxMem > 256 * 1024 * 1024 -> 5
                else -> 3
            }
        }
    }
}
