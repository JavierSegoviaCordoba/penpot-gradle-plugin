package com.javiersc.penpot.gradle.plugin.internal

import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.gradle.api.GradleException

/** Penpot can't be asked now, as without a connection: what was downloaded before is still good. */
internal class PenpotUnreachableException(message: String, cause: Throwable? = null) :
    GradleException(message, cause)

/** Penpot answers a request with an error. */
internal class PenpotAnswerException(message: String, val status: Int) : GradleException(message)

/** A file as Penpot answers it, with the [etag] that says later if it has changed. */
internal class PenpotDownloadedFile(val json: String, val etag: String?)

/** A version of a file, which a person or Penpot saved with a [label]. */
internal data class PenpotFileVersion(val id: String, val label: String)

/** Calls the RPC API of a Penpot instance with an access token. */
internal class PenpotClient(
    server: String,
    private val token: String,
    /** How long an answer can stop halfway. */
    private val silence: Duration = Duration.ofSeconds(60),
) {

    private val root: String = server.trimEnd('/')

    private val rpc: String = "$root/api/rpc/command"

    private val client: HttpClient =
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()

    /**
     * The whole file in JSON, with its pages and their shapes, or null if it is still the one of
     * [etag]. It can be tens of MB, so Penpot has longer to start its answer.
     */
    fun file(fileId: String, etag: String? = null): PenpotDownloadedFile? {
        val request: HttpRequest.Builder = request("get-file?id=${fileId.encoded()}", Whole)
        etag?.let { request.header("If-None-Match", it) }
        val response: HttpResponse<String> = send(request.GET().build(), Text)
        if (response.statusCode() == NotModified) return null
        return PenpotDownloadedFile(
            json = response.body(),
            etag = response.headers().firstValue("ETag").orElse(null),
        )
    }

    /** The ids of the libraries that a file has linked, without the ones of its libraries. */
    fun libraries(fileId: String): List<String> {
        val request: HttpRequest =
            request("get-file-libraries?file-id=${fileId.encoded()}").GET().build()
        return Json.parseToJsonElement(send(request, Text).body())
            .asArray("the libraries of a file")
            .filterIsInstance<JsonObject>()
            .filter { it.flag("isIndirect") != true }
            .mapNotNull { it.string("id") }
            .sorted()
    }

    /** The versions of a file, which people and Penpot save. */
    fun versions(fileId: String): List<PenpotFileVersion> {
        val request: HttpRequest =
            request("get-file-snapshots?file-id=${fileId.encoded()}").GET().build()
        val versions: JsonArray =
            Json.parseToJsonElement(send(request, Text).body()).asArray("the versions of a file")
        return versions.filterIsInstance<JsonObject>().map { version ->
            PenpotFileVersion(
                id = version.string("id").orEmpty(),
                label = version.string("label").orEmpty(),
            )
        }
    }

    /** The whole file as it was in the version [versionId], in the JSON of [file]. */
    fun fileVersion(fileId: String, versionId: String): String {
        val command = "get-file-snapshot?file-id=${fileId.encoded()}&id=${versionId.encoded()}"
        return send(request(command, Whole).GET().build(), Text).body()
    }

    /** Saves a file as it is now as the version [label], and gives its id. */
    fun createVersion(fileId: String, label: String): String {
        val answer: String =
            post("create-file-snapshot", mapOf("file-id" to fileId, "label" to label))
        return (Json.parseToJsonElement(answer) as? JsonObject)?.string("id")
            ?: throw GradleException("Penpot didn't say the id of the version `$label`")
    }

    fun deleteVersion(fileId: String, versionId: String) {
        post("delete-file-snapshot", mapOf("file-id" to fileId, "id" to versionId))
    }

    /** The bytes of an image of a file, as a photo, by its media id. */
    fun media(mediaId: String): ByteArray {
        val request: HttpRequest =
            HttpRequest.newBuilder(URI.create("$root/assets/by-file-media-id/${mediaId.encoded()}"))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Token $token")
                .GET()
                .build()
        return send(request, HttpResponse.BodyHandlers.ofByteArray()).body()
    }

    private fun post(command: String, parameters: Map<String, String>): String {
        val body = JsonObject(parameters.mapValues { JsonPrimitive(it.value) })
        val request: HttpRequest =
            request(command, Whole)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build()
        return send(request, Text).body()
    }

    private fun request(
        command: String,
        timeout: Duration = Duration.ofSeconds(60),
    ): HttpRequest.Builder =
        HttpRequest.newBuilder(URI.create("$rpc/$command"))
            .timeout(timeout)
            .header("Authorization", "Token $token")
            .header("Accept", "application/json")

    private fun <T> send(
        request: HttpRequest,
        handler: HttpResponse.BodyHandler<T>,
    ): HttpResponse<T> {
        val response: HttpResponse<T> =
            try {
                client.answer(request, handler, silence)
            } catch (exception: IOException) {
                val reason: String = exception.message?.let { ": $it" }.orEmpty()
                throw PenpotUnreachableException(
                    "Penpot can't be reached at ${request.uri()}$reason",
                    exception,
                )
            } catch (exception: InterruptedException) {
                Thread.currentThread().interrupt()
                throw GradleException("The request to Penpot was interrupted", exception)
            }
        val status: Int = response.statusCode()
        if (status in 200..299 || status == NotModified) return response
        if (status in 502..504) {
            throw PenpotUnreachableException("Penpot isn't available at ${request.uri()}: $status")
        }
        val reason: String =
            when (status) {
                401,
                403 -> "the access token is not valid or has no access to the file"
                404 -> "the file doesn't exist"
                else -> "HTTP $status"
            }
        throw PenpotAnswerException(
            "Penpot answered ${request.uri()} with $status: $reason",
            status,
        )
    }

    private fun String.encoded(): String = URLEncoder.encode(this, Charsets.UTF_8)

    private companion object {

        const val NotModified: Int = 304

        /** How long Penpot can take to start to answer with a whole file. */
        val Whole: Duration = Duration.ofMinutes(5)

        val Text: HttpResponse.BodyHandler<String> =
            HttpResponse.BodyHandlers.ofString(Charsets.UTF_8)
    }
}
