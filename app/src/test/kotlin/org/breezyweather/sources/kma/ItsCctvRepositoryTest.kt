/*
 * This file is part of Breezy Weather.
 *
 * Breezy Weather is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as published by the
 * Free Software Foundation, version 3 of the License.
 *
 * Breezy Weather is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public
 * License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Breezy Weather. If not, see <https://www.gnu.org/licenses/>.
 */

package org.breezyweather.sources.kma

import io.kotest.matchers.collections.shouldBeSortedBy
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import java.io.IOException

class ItsCctvRepositoryTest {

    private val lat = 35.15
    private val lon = 126.85

    private fun row(name: String, latitude: Double, url: String = "http://example.invalid/$name") =
        """{"cctvname":"$name","cctvurl":"$url","coordy":"$latitude","coordx":$lon,"cctvresolution":""}"""

    private fun body(vararg rows: String) =
        """{"response":{"coordtype":1,"datacount":${rows.size},"data":[${rows.joinToString(",")}]}}"""

    private fun client(requests: MutableList<HttpUrl>, respond: (HttpUrl) -> Pair<Int, String>) =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url
                requests.add(url)
                val (code, text) = respond(url)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("")
                    .body(text.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

    @Test
    fun parsesAndSortsByDistance() {
        val result = parseItsCctvResponse(body(row("far", 35.25), row("near", 35.16)), lat, lon)

        val items = result.shouldBeInstanceOf<CctvResult.Success>().items
        items.map { it.name } shouldBe listOf("near", "far")
        items.shouldBeSortedBy { it.distanceKm }
        items.first().distanceKm shouldBe (1.11 plusOrMinus 0.01)
        items.first().resolution shouldBe null
    }

    @Test
    fun keepsAtMostTwelve() {
        val rows = (1..20).map { row("c$it", lat + it * 0.001) }.toTypedArray()

        val result = parseItsCctvResponse(body(*rows), lat, lon)

        result.shouldBeInstanceOf<CctvResult.Success>().items shouldHaveSize 12
    }

    @Test
    fun acceptsSingleObjectAndSkipsBrokenRows() {
        val single = """{"response":{"data":${row("one", lat)}}}"""
        parseItsCctvResponse(single, lat, lon).shouldBeInstanceOf<CctvResult.Success>()

        val noUrl = body(row("bad", lat, url = ""))
        parseItsCctvResponse(noUrl, lat, lon) shouldBe CctvResult.Empty
    }

    @Test
    fun handlesEmptyAndInvalidResponses() {
        parseItsCctvResponse("""{"response":{"datacount":0}}""", lat, lon) shouldBe CctvResult.Empty
        parseItsCctvResponse("", lat, lon) shouldBe CctvResult.ServerError
        parseItsCctvResponse("<html></html>", lat, lon) shouldBe CctvResult.ServerError
    }

    @Test
    fun removesWhitespaceFromApiKey() {
        normalizeItsApiKey(" ab cd\n\tef ") shouldBe "abcdef"
        effectiveItsApiKey("  \n ") shouldBe "test"
        effectiveItsApiKey(" my key ") shouldBe "mykey"
    }

    @Test
    fun widensTheAreaWhenNothingIsFound() = runBlocking<Unit> {
        val requests = mutableListOf<HttpUrl>()
        val repository = ItsCctvRepository(client(requests) { 200 to body() })

        repository.findNearby(lat, lon, "") shouldBe CctvResult.Empty

        requests.map { it.queryParameter("type") } shouldBe listOf("all", "ex", "its", "all", "ex", "its")
        requests.first().queryParameter("apiKey") shouldBe "test"
        requests.last().queryParameter("minY")!!.toDouble() shouldBe (lat - 0.25 plusOrMinus 1e-9)
    }

    @Test
    fun fallsBackToSeparateRoadTypes() = runBlocking<Unit> {
        val repository = ItsCctvRepository(
            client(mutableListOf()) { url ->
                when (url.queryParameter("type")) {
                    "all" -> 500 to ""
                    "ex" -> 200 to body(row("ex", 35.2))
                    else -> 200 to body(row("its", 35.17))
                }
            }
        )

        val result = repository.findNearby(lat, lon, "key")

        result.shouldBeInstanceOf<CctvResult.Success>().items.map { it.name } shouldBe listOf("its", "ex")
    }

    @Test
    fun returnsFailuresWithoutThrowing() = runBlocking<Unit> {
        val rejected = ItsCctvRepository(client(mutableListOf()) { 401 to "" })
        rejected.findNearby(lat, lon, "key") shouldBe CctvResult.Unauthorized

        val offline = ItsCctvRepository(client(mutableListOf()) { throw IOException("offline") })
        offline.findNearby(lat, lon, "key") shouldBe CctvResult.NetworkError
    }
}
