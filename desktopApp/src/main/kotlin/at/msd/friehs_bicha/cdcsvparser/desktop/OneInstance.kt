package at.msd.friehs_bicha.cdcsvparser.desktop

import java.io.File
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import kotlin.concurrent.thread

/**
 * One app per data folder: two processes on one save would destroy it. The
 * lock belongs to the process and goes with it, however it ends. A second
 * start knocks at the first one's socket, which brings its window forward.
 */
class OneInstance private constructor(private val lock: FileLock, private val folder: File) {

    private var server: ServerSocketChannel? = null

    /** Calls [show] whenever another start knocks. */
    fun listen(show: () -> Unit) {
        val address = File(folder, SOCKET).toPath()
        runCatching {
            // One left by a process that was killed; the lock says that nobody listens there.
            Files.deleteIfExists(address)
            val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(UnixDomainSocketAddress.of(address))
            this.server = server
            thread(isDaemon = true, name = "second-start") {
                while (true) runCatching { server.accept().close() }.onSuccess { show() }.onFailure { return@thread }
            }
        }
    }

    /** The window is gone: a start from now on waits for the lock instead of knocking at it. */
    fun stopListening() {
        runCatching { server?.close() }
        runCatching { Files.deleteIfExists(File(folder, SOCKET).toPath()) }
    }

    fun release() {
        stopListening()
        lock.channel().close()
    }

    companion object {
        private const val LOCK = "instance.lock"

        // Short: such an address may be about 100 characters long, folder included.
        private const val SOCKET = "app.sock"

        /**
         * The app on [folder], or null once another one showed its window. One
         * that is just closing shows none any more: its end is awaited, at
         * most [limitMs] (storing everything can take 15 s).
         */
        fun ofOrShown(folder: File, limitMs: Long = 20_000, pause: (Long) -> Unit = Thread::sleep): OneInstance? {
            var waited = 0L
            while (true) {
                of(folder)?.let { return it }
                if (knock(folder)) return null
                if (waited >= limitMs) {
                    System.err.println("CDCsvParser still runs on $folder without a window.")
                    return null
                }
                pause(PAUSE_MS)
                waited += PAUSE_MS
            }
        }

        private const val PAUSE_MS = 200L

        /** null = another process runs on [folder]. */
        fun of(folder: File): OneInstance? {
            folder.mkdirs()
            val channel = FileChannel.open(File(folder, LOCK).toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            // Within one process a second try throws instead.
            val lock = try { channel.tryLock() } catch (e: OverlappingFileLockException) { null }
            if (lock == null) channel.close()
            return lock?.let { OneInstance(it, folder) }
        }

        fun knock(folder: File): Boolean = runCatching {
            SocketChannel.open(UnixDomainSocketAddress.of(File(folder, SOCKET).toPath())).close()
        }.isSuccess
    }
}
