/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.network

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

object ExteraHttpClient {
    private val publicDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val clean = hostname.trim().trimEnd('.').lowercase()
            if (clean.isEmpty() || clean == "localhost" || clean.endsWith(".localhost")
                || clean.endsWith(".local") || clean.endsWith(".internal") || clean.endsWith(".arpa")
            ) {
                throw UnknownHostException("Blocked non-public host: $hostname")
            }
            val addresses = Dns.SYSTEM.lookup(hostname).filter(::isPublicAddress)
            if (addresses.isEmpty()) {
                throw UnknownHostException("Blocked private/loopback IP for host: $hostname")
            }
            return addresses
        }
    }

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .dns(publicDns)
            .build()
    }

    fun isPublicAddress(addr: InetAddress): Boolean {
        if (addr.isLoopbackAddress || addr.isAnyLocalAddress
            || addr.isLinkLocalAddress || addr.isSiteLocalAddress
            || addr.isMulticastAddress
        ) {
            return false
        }
        val b = addr.address
        if (b.size == 4) {
            val b0 = b[0].toInt() and 0xFF
            val b1 = b[1].toInt() and 0xFF
            if (b0 == 0 || b0 == 10 || b0 == 127
                || (b0 == 100 && b1 in 64..127)
                || (b0 == 169 && b1 == 254)
                || (b0 == 172 && b1 in 16..31)
                || (b0 == 192 && b1 == 168)
            ) {
                return false
            }
        } else if (b.size == 16) {
            val b0 = b[0].toInt() and 0xFF
            if ((b0 and 0xFE) == 0xFC) return false // ULA fc00::/7
            // IPv4-mapped IPv6 ::ffff:a.b.c.d
            val isV4Mapped = (0 until 10).all { b[it] == 0.toByte() } && b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()
            if (isV4Mapped) {
                val b12 = b[12].toInt() and 0xFF
                val b13 = b[13].toInt() and 0xFF
                if (b12 == 0 || b12 == 10 || b12 == 127
                    || (b12 == 100 && b13 in 64..127)
                    || (b12 == 169 && b13 == 254)
                    || (b12 == 172 && b13 in 16..31)
                    || (b12 == 192 && b13 == 168)
                ) {
                    return false
                }
            }
        }
        return true
    }

    @Throws(IOException::class)
    fun executeHttpsRedirects(
        initialRequest: Request,
        allowedHost: String? = null,
        maxHops: Int = 5,
    ): Response {
        var currentReq = initialRequest
        for (hop in 0..maxHops) {
            val url = currentReq.url
            if (!url.isHttps || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty()) {
                throw IOException("Disallowed URL scheme, port, or userinfo")
            }
            if (allowedHost != null && !url.host.equals(allowedHost, ignoreCase = true)) {
                throw IOException("Disallowed host: ${url.host}")
            }
            val resp = client.newCall(currentReq).execute()
            val code = resp.code
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                val location = resp.header("Location")
                resp.close()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect without Location header")
                }
                val nextUrl = url.resolve(location) ?: location.toHttpUrlOrNull()
                    ?: throw IOException("Invalid redirect Location")
                if (!nextUrl.isHttps || nextUrl.port != 443 || nextUrl.username.isNotEmpty() || nextUrl.password.isNotEmpty()) {
                    throw IOException("Disallowed redirect target")
                }
                if (allowedHost != null && !nextUrl.host.equals(allowedHost, ignoreCase = true)) {
                    throw IOException("Disallowed redirect host: ${nextUrl.host}")
                }
                val sameOrigin = url.scheme == nextUrl.scheme
                    && url.host.equals(nextUrl.host, ignoreCase = true)
                    && url.port == nextUrl.port
                val reqBuilder = currentReq.newBuilder().url(nextUrl)
                if (!sameOrigin) {
                    reqBuilder.removeHeader("Authorization")
                    reqBuilder.removeHeader("Cookie")
                    reqBuilder.removeHeader("If-None-Match")
                }
                if (code == 303 || ((code == 301 || code == 302) && currentReq.method != "GET" && currentReq.method != "HEAD")) {
                    reqBuilder.method("GET", null)
                }
                currentReq = reqBuilder.build()
                continue
            }
            return resp
        }
        throw IOException("Too many redirects")
    }
}
