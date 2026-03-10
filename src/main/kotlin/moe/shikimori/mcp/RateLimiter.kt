package moe.shikimori.mcp

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RateLimiter(
    private val maxPerSecond: Int = 5,
    private val maxPerMinute: Int = 90,
) {
    private val mutex = Mutex()
    private val secondWindow = ArrayDeque<Long>()
    private val minuteWindow = ArrayDeque<Long>()

    suspend fun acquire() {
        while (true) {
            val waitMs = mutex.withLock {
                val now = System.currentTimeMillis()
                while (secondWindow.isNotEmpty() && now - secondWindow.first() > 1_000) {
                    secondWindow.removeFirst()
                }
                while (minuteWindow.isNotEmpty() && now - minuteWindow.first() > 60_000) {
                    minuteWindow.removeFirst()
                }

                when {
                    secondWindow.size >= maxPerSecond ->
                        secondWindow.first() + 1_001 - now

                    minuteWindow.size >= maxPerMinute ->
                        minuteWindow.first() + 60_001 - now

                    else -> {
                        secondWindow.addLast(now)
                        minuteWindow.addLast(now)
                        0L
                    }
                }
            }
            if (waitMs <= 0) break
            delay(waitMs)
        }
    }
}
