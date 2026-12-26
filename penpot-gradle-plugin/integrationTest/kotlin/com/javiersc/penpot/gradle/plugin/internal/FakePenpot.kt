package com.javiersc.penpot.gradle.plugin.internal

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** A Penpot server on this computer, which answers what the plugin asks and keeps the requests. */
internal class FakePenpot(private val token: String = "secret") : AutoCloseable {

    /** A file of the server: its JSON and its `ETag`, with the libraries that it links. */
    class File(var json: String, var etag: String, val libraries: List<String> = emptyList())

    /** A version of a file that a person saved. */
    class Version(val id: String, val label: String, val json: String)

    val files: MutableMap<String, File> = linkedMapOf()

    val versions: MutableMap<String, MutableList<Version>> = linkedMapOf()

    /** The images by their id: the ones that aren't here are `404`. */
    val media: MutableMap<String, ByteArray> = linkedMapOf()

    /** The files whose versions can't be saved: Penpot answers `500`. */
    val failingVersions: MutableSet<String> = linkedSetOf()

    /** The requests, as `GET get-file?id=a`. */
    val requests: MutableList<String> = mutableListOf()

    private val server: HttpServer =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/rpc/command/") { exchange -> answer(exchange) }
            createContext("/assets/by-file-media-id/") { exchange -> answer(exchange) }
            start()
        }

    val url: String = "http://127.0.0.1:${server.address.port}"

    private fun answer(exchange: HttpExchange) {
        val command: String = exchange.requestURI.path.substringAfterLast("/")
        requests +=
            "${exchange.requestMethod} $command${exchange.requestURI.rawQuery?.let { "?$it" }.orEmpty()}"
        if (exchange.requestHeaders.getFirst("Authorization") != "Token $token") {
            return exchange.send(403)
        }
        val query: Map<String, String> =
            exchange.requestURI.rawQuery
                .orEmpty()
                .split("&")
                .filter { it.contains("=") }
                .associate { it.substringBefore("=") to it.substringAfter("=") }
        if (exchange.requestURI.path.startsWith("/assets/")) {
            val bytes: ByteArray? = media[command]
            return if (bytes == null) exchange.send(404) else exchange.send(200, bytes)
        }
        when (command) {
            "get-file" -> {
                val file: File = files[query["id"]] ?: return exchange.send(404)
                if (exchange.requestHeaders.getFirst("If-None-Match") == file.etag) {
                    return exchange.send(304)
                }
                exchange.responseHeaders.add("ETag", file.etag)
                exchange.send(200, file.json.toByteArray())
            }
            "get-file-libraries" -> {
                val file: File = files[query["file-id"]] ?: return exchange.send(404)
                val list: String = file.libraries.joinToString { """{"id":"$it"}""" }
                exchange.send(200, "[$list]".toByteArray())
            }
            "get-file-snapshots" -> {
                val list: String =
                    versions[query["file-id"]].orEmpty().joinToString {
                        """{"id":"${it.id}","label":"${it.label}"}"""
                    }
                exchange.send(200, "[$list]".toByteArray())
            }
            "get-file-snapshot" -> {
                val version: Version? =
                    versions[query["file-id"]]?.firstOrNull { it.id == query["id"] }
                if (version == null) exchange.send(404)
                else exchange.send(200, version.json.toByteArray())
            }
            "create-file-snapshot" -> {
                val body: JsonObject = exchange.body()
                val file: String = body.string("file-id").orEmpty()
                if (file in failingVersions) return exchange.send(500)
                val id = "v-${versions.values.sumOf { it.size } + 1}"
                versions.getOrPut(file) { mutableListOf() } +=
                    Version(id, body.string("label").orEmpty(), "{}")
                exchange.send(200, """{"id":"$id"}""".toByteArray())
            }
            "delete-file-snapshot" -> {
                val body: JsonObject = exchange.body()
                versions[body.string("file-id")]?.removeAll { it.id == body.string("id") }
                exchange.send(200, "null".toByteArray())
            }
            else -> exchange.send(404)
        }
    }

    private fun HttpExchange.body(): JsonObject =
        Json.parseToJsonElement(requestBody.readBytes().decodeToString()) as JsonObject

    private fun HttpExchange.send(status: Int, body: ByteArray? = null) {
        if (body == null) {
            sendResponseHeaders(status, -1)
        } else {
            sendResponseHeaders(status, body.size.toLong())
            responseBody.write(body)
        }
        close()
    }

    /** Stops answering, as when there is no connection. */
    fun stop() {
        server.stop(0)
    }

    override fun close() {
        stop()
    }
}
