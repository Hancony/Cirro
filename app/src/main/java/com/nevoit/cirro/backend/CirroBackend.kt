package com.nevoit.cirro.backend

import java.io.File

internal interface CirroBackend {
    val music: MusicBackend
    val lyrics: LyricsBackend
    val matching: CatalogMatchingBackend
    val reporting: PlaybackReportingBackend

    fun initialize(storageDirectory: File)
    fun restoreCredentials(credentials: String)
    fun acceptCredentials(credentials: String)
    fun clearCredentials()
}
