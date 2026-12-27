package at.msd.friehs_bicha.cdcsvparser.core

import kotlinx.atomicfu.atomic
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.map

/**
 * One output of the core (a parse result, the chart series, the wallet
 * list, …): the latest post plus an event per post.
 *
 * Deliberately NOT a StateFlow: every post is an event even when it equals
 * the previous one — re-importing the same file posts an equal
 * [ParseData], and the parse screen must still see it (progress dialog,
 * notes). Posting is thread-safe and immediately visible to [value].
 */
class CoreFeed<T : Any> {

    private class Post<T>(val seq: Long, val value: T)

    private val nextSeq = atomic(0L)
    private val shared = MutableSharedFlow<Post<T>>(
        replay = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** The latest posted value; null before the first post. */
    val value: T?
        get() = shared.replayCache.lastOrNull()?.value

    /** Every post, starting with the latest one for a new collector. */
    val values: Flow<T> = shared.map { it.value }

    fun post(value: T) {
        shared.tryEmit(Post(nextSeq.incrementAndGet(), value))
    }

    /** Remembers the last post one consumer saw (it outlives the consumer's collection). */
    class Cursor {
        internal var seq = 0L
    }

    /** True while a post waits that [cursor]'s consumer has not seen. */
    fun hasNewerThan(cursor: Cursor): Boolean = (shared.replayCache.lastOrNull()?.seq ?: 0L) > cursor.seq

    /**
     * Delivers every post newer than [cursor] (the latest one first), then
     * keeps delivering — a consumer that stops and resumes collecting sees
     * only what it missed, never the same post twice.
     */
    suspend fun collectSince(cursor: Cursor, block: suspend (T) -> Unit) {
        shared.collect { post ->
            if (post.seq > cursor.seq) {
                cursor.seq = post.seq
                block(post.value)
            }
        }
    }
}
