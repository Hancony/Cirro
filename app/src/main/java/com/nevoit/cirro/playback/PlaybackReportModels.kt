package com.nevoit.cirro.playback

import kotlinx.serialization.Serializable

@Serializable
internal data class ReportBatch(val events: List<ListeningEvent>, val nextSequence: Long)
