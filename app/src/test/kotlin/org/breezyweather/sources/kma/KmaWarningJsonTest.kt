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

import io.kotest.matchers.shouldBe
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.breezyweather.sources.kma.json.WrnStatusResponse
import org.breezyweather.sources.kma.json.requireItems
import org.junit.jupiter.api.Test

/**
 * 기상특보 현황(getPwnStatus) 응답 파싱.
 * 공공데이터포털은 항목이 1개면 객체로, 없으면 빈 문자열로 돌려주기도 한다.
 */
class KmaWarningJsonTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        isLenient = false
    }

    @Test
    fun parsesWarningStatusItemsInArrayForm() {
        val body = """
            {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL_SERVICE"},
            "body":{"dataType":"JSON","items":{"item":[
              {"tmFc":"202612101600","tmSeq":"12","tmEf":"202612101800","t6":"o 폭염경보 : 광주광역시","t7":"o 없음","other":"없음"},
              {"tmFc":"202612101200","tmSeq":"11","tmEf":"202612101300","t6":"o 호우주의보 : 전라남도(곡성북부)","t7":"o 없음","other":"없음"}
            ]},"pageNo":1,"numOfRows":10,"totalCount":2}}}
        """.trimIndent()

        val items = json.decodeFromString(WrnStatusResponse.serializer(), body).requireItems()
        items.size shouldBe 2
        items[0].tmEf shouldBe "202612101800"
        items[0].t6 shouldBe "o 폭염경보 : 광주광역시"
        items[1].tmSeq shouldBe "11"
    }

    @Test
    fun parsesSingleWarningStatusItemReturnedAsObject() {
        val body = """
            {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL_SERVICE"},
            "body":{"items":{"item":{"tmFc":"202612101600","tmEf":"202612101800","t6":"o 대설경보 : 강원도(강릉평지)"}}}}}
        """.trimIndent()

        val items = json.decodeFromString(WrnStatusResponse.serializer(), body).requireItems()
        items.size shouldBe 1
        items[0].t6 shouldBe "o 대설경보 : 강원도(강릉평지)"
    }

    @Test
    fun returnsEmptyListWhenThereIsNoWarning() {
        val noData = """
            {"response":{"header":{"resultCode":"03","resultMsg":"NO_DATA"},"body":{"items":""}}}
        """.trimIndent()
        json.decodeFromString(WrnStatusResponse.serializer(), noData).requireItems().size shouldBe 0

        val emptyItems = """
            {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL_SERVICE"},"body":{"items":""}}}
        """.trimIndent()
        json.decodeFromString(WrnStatusResponse.serializer(), emptyItems).requireItems().size shouldBe 0
    }

    @Test
    fun throwsWhenServiceIsNotApplied() {
        val body = """
            {"OpenAPI_ServiceResponse":{"cmmMsgHeader":{"errMsg":"SERVICE_KEY_IS_NOT_REGISTERED_ERROR",
            "returnAuthMsg":"등록되지 않은 서비스키","returnReasonCode":"30"}}}
        """.trimIndent()

        try {
            json.decodeFromString(WrnStatusResponse.serializer(), body).requireItems()
            throw AssertionError("예외가 나야 한다")
        } catch (e: SerializationException) {
            e.message shouldBe "등록되지 않은 서비스키"
        }
    }
}
