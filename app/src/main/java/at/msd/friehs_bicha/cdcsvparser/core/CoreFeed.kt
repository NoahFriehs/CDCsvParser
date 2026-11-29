package at.msd.friehs_bicha.cdcsvparser.core

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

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

    private val nextSeq = AtomicLong()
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

    /**
     * Calls [block] for the latest post and every later one while [owner]
     * is at least STARTED; a post already delivered to this observer is
     * not delivered again after a stop/start (the LiveData contract the
     * screens' one-shot side effects rely on).
     */
    fun observe(owner: LifecycleOwner, block: (T) -> Unit) {
        var lastSeen = 0L
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                shared.collect { post ->
                    if (post.seq > lastSeen) {
                        lastSeen = post.seq
                        block(post.value)
                    }
                }
            }
        }
    }
}
