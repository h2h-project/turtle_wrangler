package org.hopeturtles.wrangler.ble

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Serial GATT operation queue.
 *
 * Android's BluetoothGatt allows exactly ONE outstanding operation: a second
 * read/write/descriptor-write issued before the previous callback fires fails
 * silently (returns false or is dropped). Every GATT operation in the app goes
 * through [run], which holds a mutex until the operation's callback completes
 * the deferred (or the timeout passes).
 *
 * Usage (inside TurtleConnection):
 *     val bytes = queue.run<ByteArray?> { done -> gatt.readCharacteristic(ch); pendingRead = done }
 * and the GATT callback completes `pendingRead`.
 */
class GattQueue(private val timeoutMs: Long = 5_000, private val lateMs: Long = 30_000) {
    private val mutex = Mutex()

    /**
     * An operation that timed out but that Android still counts as in
     * flight. Until its callback arrives every new operation is refused at
     * once (a slow turtle that doesn't acknowledge a write in time leaves
     * one of these), so the next [run] waits for it first.
     */
    @Volatile private var late: CompletableDeferred<*>? = null

    /**
     * Run one GATT operation. [start] issues it and returns false if Android
     * refused to start it; the callback must later complete [done].
     * Returns the callback's value, or null on refusal / timeout.
     */
    suspend fun <T> run(start: (done: CompletableDeferred<T>) -> Boolean): T? = mutex.withLock {
        late?.let { withTimeoutOrNull(lateMs) { it.join() } }
        late = null
        val done = CompletableDeferred<T>()
        if (!start(done)) return@withLock null
        val value = withTimeoutOrNull(timeoutMs) { done.await() }
        if (value == null && !done.isCompleted) late = done
        value
    }

    /** The GATT link was closed: nothing is in flight any more. */
    fun reset() {
        late?.cancel()
        late = null
    }
}
