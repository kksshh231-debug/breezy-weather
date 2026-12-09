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
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.breezyweather.sources.kma.json.AirQualityResponse
import org.breezyweather.sources.kma.json.AirStationResponse
import org.breezyweather.sources.kma.json.KmaForecastResponse
import org.breezyweather.sources.kma.json.requireItems
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class KmaJsonTest {

    // HttpModule의 JsonClient와 같은 설정
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        isLenient = false
    }

    @Test
    fun parsesForecastItemsInArrayForm() {
        val body = """
            {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL_SERVICE"},
            "body":{"dataType":"JSON","items":{"item":[
              {"baseDate":"20261210","baseTime":"0200","category":"TMP","fcstDate":"20261210","fcstTime":"0300","fcstValue":"1","nx":58,"ny":74},
              {"baseDate":"20261210","baseTime":"0200","category":"PTY","fcstDate":"20261210","fcstTime":"0300","fcstValue":"0","nx":58,"ny":74}
            ]},"pageNo":1,"numOfRows":1000,"totalCount":2}}}
        """.trimIndent()

        val items = json.decodeFromString(KmaForecastResponse.serializer(), body).requireItems()
        items shouldHaveSize 2
        items[0].category shouldBe "TMP"
        items[0].fcstValue shouldBe "1"
        items[1].category shouldBe "PTY"
    }

    @Test
    fun parsesForecastItemsWhenOnlyOneItemIsReturnedAsObject() {
        val body = """
            {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL_SERVICE"},
            "body":{"items":{"item":{"category":"T1H","fcstDate":"20261210","fcstTime":"0400","fcstValue":"3.1"}}}}}
        """.trimIndent()

        val items = json.decodeFromString(KmaForecastResponse.serializer(), body).requireItems()
        items shouldHaveSize 1
        items[0].fcstValue shouldBe "3.1"
    }

    @Test
    fun returnsEmptyListWhenNoData() {
        val noData = """
            {"response":{"header":{"resultCode":"03","resultMsg":"NO_DATA"},"body":{"items":""}}}
        """.trimIndent()
        json.decodeFromString(KmaForecastResponse.serializer(), noData).requireItems() shouldHaveSize 0

        val emptyItems = """
            {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL_SERVICE"},"body":{"items":""}}}
        """.trimIndent()
        json.decodeFromString(KmaForecastResponse.serializer(), emptyItems).requireItems() shouldHaveSize 0
    }

    @Test
    fun throwsWhenServiceReturnsErrorEnvelope() {
        val error = """
            {"OpenAPI_ServiceResponse":{"cmmMsgHeader":{
              "errMsg":"SERVICE_KEY_IS_NOT_REGISTERED_ERROR",
              "returnAuthMsg":"등록되지 않은 서비스키",
              "returnReasonCode":"30"}}}
        """.trimIndent()

        val exception = assertThrows<SerializationException> {
            json.decodeFromString(KmaForecastResponse.serializer(), error).requireItems()
        }
        exception.message shouldBe "등록되지 않은 서비스키"
    }

    @Test
    fun parsesUltraSrtNcstObservationValue() {
        val body = """
            {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL_SERVICE"},
            "body":{"items":{"item":[
              {"baseDate":"20261210","baseTime":"0400","category":"T1H","obsrValue":"3.1","nx":58,"ny":74},
              {"baseDate":"20261210","baseTime":"0400","category":"PTY","obsrValue":"0","nx":58,"ny":74}
            ]}}}}
        """.trimIndent()

        val items = json.decodeFromString(KmaForecastResponse.serializer(), body).requireItems()
        items shouldHaveSize 2
        items[0].category shouldBe "T1H"
        items[0].fcstValue shouldBe ""
        items[0].obsrValue shouldBe "3.1"
    }

    @Test
    fun parsesAirQualityItemsWithNumericValues() {
        val body = """
            {"response":{"body":{"totalCount":2,"items":[
              {"dataTime":"2026-12-10 03:00","stationName":"치평동","mangName":"도시대기",
               "so2Value":"0.003","coValue":"0.5","o3Value":0.032,"no2Value":"0.021",
               "pm10Value":"42","pm25Value":"23","khaiValue":"72"},
              {"dataTime":"2026-12-10 04:00","stationName":"치평동","mangName":"도시대기",
               "so2Value":"0.004","coValue":"0.6","o3Value":"0.033","no2Value":"0.022",
               "pm10Value":"-","pm25Value":"25","khaiValue":"75"}
            ],"pageNo":1,"numOfRows":100},"header":{"resultMsg":"NORMAL_CODE","resultCode":"00"}}}
        """.trimIndent()

        val items = json.decodeFromString(AirQualityResponse.serializer(), body).requireItems()
        items shouldHaveSize 2
        items[1].stationName shouldBe "치평동"
        items[1].pm25Value shouldBe "25"
        items[1].pm10Value shouldBe "-"
        items[0].o3Value shouldBe "0.032"
    }

    @Test
    fun parsesStationListWithCoordinates() {
        val body = """
            {"response":{"body":{"totalCount":1,"items":[
              {"stationName":"치평동","addr":"광주 서구 치평동 1200-1","year":"2001",
               "mangName":"도시대기","item":"SO2, CO, O3, NO2, PM10, PM25",
               "dmX":"35.149","dmY":"126.842"}
            ]},"header":{"resultMsg":"NORMAL_CODE","resultCode":"00"}}}
        """.trimIndent()

        val items = json.decodeFromString(AirStationResponse.serializer(), body).requireItems()
        items shouldHaveSize 1
        items[0].stationName shouldBe "치평동"
        items[0].dmX shouldBe "35.149"
        items[0].dmY shouldBe "126.842"
    }
}

class AirKoreaSidoTest {

    @Test
    fun gwangjuGeumhoDongIsGwangju() {
        AirKoreaSido.resolve(35.1300, 126.8500) shouldBe "광주"
    }

    @Test
    fun seoulIsSeoulNotGyeonggi() {
        AirKoreaSido.resolve(37.5665, 126.9780) shouldBe "서울"
    }

    @Test
    fun busanIsBusanNotGyeongnam() {
        AirKoreaSido.resolve(35.1796, 129.0756) shouldBe "부산"
    }

    @Test
    fun sejongIsSejongNotChungnam() {
        AirKoreaSido.resolve(36.4800, 127.2890) shouldBe "세종"
    }

    @Test
    fun mokpoIsJeonnam() {
        AirKoreaSido.resolve(34.8118, 126.3922) shouldBe "전남"
    }

    @Test
    fun jejuIsJeju() {
        AirKoreaSido.resolve(33.4996, 126.5312) shouldBe "제주"
    }
}
