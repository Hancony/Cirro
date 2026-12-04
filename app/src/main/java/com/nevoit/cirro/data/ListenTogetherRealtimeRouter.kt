package com.nevoit.cirro.data

import com.nevoit.cirro.backend.CirroBackend

import kotlinx.coroutines.flow.Flow

/** Native subscriptions share the verified account's connection and acknowledgements. */
class ListenTogetherRealtimeRouter internal constructor(private val backend: CirroBackend) {
    fun events(userId: Long): Flow<ListenTogetherRealtimeNotice> =
        ListenTogetherRealtime(backend, userId).events("account-$userId", 0)
}
