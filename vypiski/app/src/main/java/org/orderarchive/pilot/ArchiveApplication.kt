package org.orderarchive.pilot

import android.app.Application

class ArchiveApplication : Application() {
    val runtime: ArchiveRuntime by lazy { ArchiveRuntime(this) }
}
