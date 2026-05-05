package com.omnidoc.core.nativebridge

object NativeRenderBridge {
    init {
        runCatching { System.loadLibrary("omnidoc_renderer") }
    }

    external fun openDocument(path: String): Long
    external fun renderPage(handle: Long, page: Int, width: Int, height: Int): IntArray
    external fun closeDocument(handle: Long)
}
