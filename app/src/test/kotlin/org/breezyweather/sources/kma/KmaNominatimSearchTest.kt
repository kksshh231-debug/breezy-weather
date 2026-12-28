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

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import java.io.IOException

class KmaNominatimSearchTest {

    private val dong = """{"lat":"37.500600","lon":"127.036400","name":"역삼동",
        "address":{"suburb":"역삼동","borough":"강남구","city":"서울특별시","country_code":"kr"}}"""

    private val road = """{"lat":"37.572000","lon":"126.976900","name":"세종대로",
        "address":{"road":"세종대로","neighbourhood":"세종로","borough":"종로구","city":"서울특별시"}}"""

    private val provinceRoad = """{"lat":"37.360000","lon":"127.110000","name":"예시로",
        "address":{"road":"예시로","suburb":"정자동","borough":"분당구","city":"성남시","province":"경기도"}}"""

    private fun client(code: Int, body: String, onRequest: (HttpUrl, String?) -> Unit = { _, _ -> }) =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                onRequest(chain.request().url, chain.request().header("User-Agent"))
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

    @Test
    fun mapsDongInMetropolitanCity() {
        val result = parseKmaNominatimResponse("[$dong]").single()

        result.admin1 shouldBe "서울특별시"
        result.city shouldBe "강남구"
        result.district shouldBe "역삼동"
        result.country shouldBe "대한민국"
        result.countryCode shouldBe "KR"
        result.timeZoneId shouldBe "Asia/Seoul"
        result.latitude shouldBe 37.5006
        result.longitude shouldBe 127.0364
    }

    @Test
    fun mapsRoadNames() {
        val results = parseKmaNominatimResponse("[$road,$provinceRoad]")

        results.map { listOf(it.admin1, it.city, it.district) } shouldBe listOf(
            listOf("서울특별시", "종로구", "세종로 세종대로"),
            listOf("경기도", "성남시", "분당구 정자동 예시로")
        )
        results.all { it.timeZoneId == "Asia/Seoul" } shouldBe true
    }

    @Test
    fun mergesSegmentsAndSkipsBrokenRows() {
        val broken = """{"lat":"x","lon":"127.0","address":{"city":"서울특별시"}}"""

        parseKmaNominatimResponse("[$road,$road,$broken]") shouldHaveSize 1
    }

    @Test
    fun returnsEmptyListForInvalidBodies() {
        listOf("", "[]", "{}", "<html></html>").forEach {
            parseKmaNominatimResponse(it) shouldBe emptyList()
        }
    }

    @Test
    fun sendsPolicyHeaderAndKoreanQuery() {
        var url: HttpUrl? = null
        var userAgent: String? = null
        val search = KmaNominatimSearch(
            client(200, "[$dong]") { requestUrl, header ->
                url = requestUrl
                userAgent = header
            }
        )

        search.search(" 역삼동 ") shouldHaveSize 1

        userAgent shouldBe "BreezyKMA/6.2.3 (Android)"
        url!!.queryParameter("q") shouldBe "역삼동"
        url!!.queryParameter("countrycodes") shouldBe "kr"
        url!!.queryParameter("accept-language") shouldBe "ko"
    }

    @Test
    fun treatsMergedGwangjuAsMetropolitan() {
        listOf("광주", "광주광역시").forEach { city ->
            val body = """[{"lat":"35.150000","lon":"126.890000","name":"예시로",
                "address":{"road":"예시로","borough":"서구","city":"$city","province":"전남광주통합특별시"}}]"""

            val result = parseKmaNominatimResponse(body).single()

            result.admin1 shouldBe "전남광주통합특별시"
            result.city shouldBe "서구"
            result.district shouldBe "예시로"
        }
    }

    @Test
    fun mergesLocalAndRemoteWithoutDuplicates() {
        val local = KmaLocations.search("광주 서구").map { kmaAddressInfo(it) }
        val remote = parseKmaNominatimResponse(
            """[{"lat":"35.150000","lon":"126.890000","name":"서구",
                "address":{"borough":"서구","city":"광주","province":"전남광주통합특별시"}},$dong]"""
        )

        val merged = mergeKmaSearchResults(local, remote)

        merged shouldHaveSize local.size + 1
        merged.take(local.size) shouldBe local
        merged.last().district shouldBe "역삼동"
    }

    @Test
    fun skipsRequestForShortQueries() {
        var requests = 0
        val search = KmaNominatimSearch(client(200, "[]") { _, _ -> requests++ })

        listOf("", "  ", "동", " 동 ").forEach { search.search(it) shouldBe emptyList() }

        requests shouldBe 0
    }

    @Test
    fun distinguishesFailureCauses() {
        KmaNominatimSearch(client(403, "")).searchWithStatus("역삼동") shouldBe NominatimResult.Blocked
        KmaNominatimSearch(client(429, "")).searchWithStatus("역삼동") shouldBe NominatimResult.RateLimited
        KmaNominatimSearch(client(500, "")).searchWithStatus("역삼동") shouldBe NominatimResult.Failed
    }

    @Test
    fun returnsEmptyListOnFailures() {
        KmaNominatimSearch(client(429, "")).search("역삼동") shouldBe emptyList()
        val offline = OkHttpClient.Builder().addInterceptor { throw IOException("offline") }.build()
        KmaNominatimSearch(offline).search("역삼동") shouldBe emptyList()
    }
}
