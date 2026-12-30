package com.javiersc.penpot.gradle.plugin.internal

import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandler
import java.net.http.HttpResponse.BodySubscriber
import java.nio.ByteBuffer
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ExecutionException
import java.util.concurrent.Flow
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong

/**
 * Sends [request] and waits for its whole answer. The timeout of a request of Java ends with its
 * headers, so an answer that stops halfway would never end: here it fails after a [silence] without
 * a byte. An answer that is only slow can take as long as it needs.
 */
internal fun <T> HttpClient.answer(
    request: HttpRequest,
    handler: BodyHandler<T>,
    silence: Duration,
): HttpResponse<T> {
    val heard = AtomicLong(0)
    val answer: CompletableFuture<HttpResponse<T>> =
        sendAsync(request) { info ->
            heard.set(System.nanoTime())
            HeardBody(handler.apply(info), heard)
        }
    val step: Long = minOf(silence.toMillis(), 1_000)
    try {
        while (true) {
            try {
                return answer.get(step, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                val last: Long = heard.get()
                // Until the headers, the timeout of the request is the one that ends it
                if (last != 0L && System.nanoTime() - last > silence.toNanos()) {
                    throw IOException("the answer stopped halfway for ${silence.toSeconds()} s")
                }
            }
        }
    } catch (exception: ExecutionException) {
        throw exception.cause ?: exception
    } finally {
        // It does nothing if the answer is complete
        answer.cancel(true)
    }
}

/** The body of an answer, which writes in [heard] when its last bytes came. */
private class HeardBody<T>(
    private val body: BodySubscriber<T>,
    private val heard: AtomicLong,
) : BodySubscriber<T> {

    override fun getBody(): CompletionStage<T> = body.body

    override fun onSubscribe(subscription: Flow.Subscription) = body.onSubscribe(subscription)

    override fun onNext(item: List<ByteBuffer>) {
        heard.set(System.nanoTime())
        body.onNext(item)
    }

    override fun onError(throwable: Throwable) = body.onError(throwable)

    override fun onComplete() = body.onComplete()
}
