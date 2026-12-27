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
import java.util.Locale

class ItsCctvRepositoryTest {

    private val lat = 36.5
    private val lon = 127.5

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
        val result = parseItsCctvResponse(body(row("far", 36.6), row("near", 36.51)), lat, lon)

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
        parseItsCctvResponse("", lat, lon) shouldBe CctvResult.ServerError("EMPTY HTTP 200")
        parseItsCctvResponse("<html></html>", lat, lon) shouldBe CctvResult.ServerError("HTML HTTP 200")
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

        requests.map { it.queryParameter("type") } shouldBe listOf("ex", "its", "ex", "its")
        requests.first().queryParameter("apiKey") shouldBe "test"
        requests.last().queryParameter("minY")!!.toDouble() shouldBe (lat - 0.25 plusOrMinus 1e-9)
    }

    @Test
    fun mergesBothRoadTypesEvenWhenExpresswaySucceeds() = runBlocking<Unit> {
        val requests = mutableListOf<HttpUrl>()
        val shared = row("shared", 36.55)
        val repository = ItsCctvRepository(
            client(requests) { url ->
                if (url.queryParameter("type") == "ex") {
                    200 to body(row("ex-far", 36.6), shared)
                } else {
                    200 to body(shared, row("its-near", 36.51))
                }
            }
        )

        val result = repository.findNearby(lat, lon, "key")

        requests.map { it.queryParameter("type") } shouldBe listOf("ex", "its")
        requests.map { it.queryParameter("cctvType") } shouldBe listOf("1", "1")
        result.shouldBeInstanceOf<CctvResult.Success>().items.map { it.name } shouldBe
            listOf("its-near", "shared", "ex-far")
    }

    @Test
    fun removesDuplicateUrls() {
        val url = "http://example.invalid/same"

        val result = parseItsCctvResponse(body(row("a", 36.51, url), row("b", 36.52, url)), lat, lon)

        result.shouldBeInstanceOf<CctvResult.Success>().items.map { it.name } shouldBe listOf("a")
    }

    @Test
    fun keepsSuccessWhenOneRoadTypeFails() = runBlocking<Unit> {
        listOf("ex", "its").forEach { working ->
            listOf(500 to "", 200 to body()).forEach { other ->
                val repository = ItsCctvRepository(
                    client(mutableListOf()) { url ->
                        if (url.queryParameter("type") == working) 200 to body(row(working, 36.51)) else other
                    }
                )

                val result = repository.findNearby(lat, lon, "key")

                result.shouldBeInstanceOf<CctvResult.Success>().items.map { it.name } shouldBe listOf(working)
            }
        }
    }

    @Test
    fun returnsFailuresWithoutThrowing() = runBlocking<Unit> {
        val rejected = ItsCctvRepository(client(mutableListOf()) { 401 to "" })
        rejected.findNearby(lat, lon, "key") shouldBe CctvResult.Unauthorized

        val offline = ItsCctvRepository(client(mutableListOf()) { throw IOException("offline") })
        offline.findNearby(lat, lon, "key") shouldBe CctvResult.NetworkError
    }

    @Test
    fun parsesXmlSuccess() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <response>
                <coordtype>1</coordtype>
                <datacount>2</datacount>
                <data>
                    <cctvname>far</cctvname><cctvurl>http://example.invalid/far?a=1&amp;b=2</cctvurl>
                    <coordy>36.6</coordy><coordx>$lon</coordx><cctvresolution/>
                </data>
                <data>
                    <cctvname><![CDATA[near;]]></cctvname><cctvurl>https://example.invalid/near</cctvurl>
                    <coordy>36.51</coordy><coordx>$lon</coordx><cctvresolution>720x480</cctvresolution>
                </data>
            </response>"""

        val items = parseItsCctvResponse(xml, lat, lon).shouldBeInstanceOf<CctvResult.Success>().items

        items.map { it.name } shouldBe listOf("near", "far")
        items.first().resolution shouldBe "720x480"
        items.last().url shouldBe "http://example.invalid/far?a=1&b=2"
    }

    @Test
    fun recognizesXmlAuthError() {
        val xml = "<response><header><resultCode>4</resultCode><resultMsg>인증키가 유효하지 않습니다.</resultMsg>" +
            "</header><body/></response>"

        parseItsCctvResponse(xml, lat, lon) shouldBe CctvResult.Unauthorized
    }

    @Test
    fun describesHtmlErrorWithoutLeakingBody() = runBlocking<Unit> {
        val html = "<!DOCTYPE html><html><body>36.500000 apiKey=secretkey https://example.invalid/</body></html>"
        val repository = ItsCctvRepository(client(mutableListOf()) { 200 to html })

        repository.findNearby(lat, lon, "secretkey") shouldBe CctvResult.ServerError("HTML HTTP 200")
    }

    @Test
    fun keepsFirstErrorDetailAndRemovesSensitiveText() = runBlocking<Unit> {
        val message = "limit secretkey 36.500000 https://example.invalid/?minX=1"
        val repository = ItsCctvRepository(
            client(mutableListOf()) { url ->
                if (url.queryParameter("type") == "ex") {
                    429 to """{"header":{"resultCode":22,"resultMsg":"$message"}}"""
                } else {
                    500 to ""
                }
            }
        )

        repository.findNearby(lat, lon, "secretkey") shouldBe CctvResult.ServerError("HTTP 429 22 limit")
    }

    @Test
    fun sendsFixedDecimalCoordinatesInAnyLocale() = runBlocking<Unit> {
        val previous = Locale.getDefault()
        val requests = mutableListOf<HttpUrl>()
        try {
            Locale.setDefault(Locale.GERMANY)
            ItsCctvRepository(client(requests) { 200 to body(row("a", lat)) }).findNearby(lat, lon, "")
        } finally {
            Locale.setDefault(previous)
        }

        requests.first().queryParameter("minX") shouldBe "127.380000"
        requests.first().queryParameter("maxY") shouldBe "36.620000"
    }
}
