package com.nevoit.cirro.playback

/** 清理和加载共享这一把锁，避免检查后又有加载器开始使用同一资源。 */
internal class AudioCacheMaintenance {
    private val active = mutableMapOf<String, Int>()

    @Synchronized
    fun acquire(key: String) {
        active[key] = (active[key] ?: 0) + 1
    }

    @Synchronized
    fun release(key: String) {
        val count = active[key] ?: return
        if (count == 1) active.remove(key) else active[key] = count - 1
    }

    @Synchronized
    fun clearUnused(keys: Set<String>, remove: (String) -> Unit) {
        keys.filterNot { it in active }.forEach(remove)
    }
}
