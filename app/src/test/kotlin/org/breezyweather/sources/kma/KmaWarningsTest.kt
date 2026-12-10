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

import breezyweather.domain.weather.reference.AlertSeverity
import io.kotest.matchers.shouldBe
import org.breezyweather.sources.kma.json.KmaWarningStatusItem
import org.junit.jupiter.api.Test

/**
 * 기상청 특보현황(getPwnStatus) t6 문장 해석과 지역 필터.
 *
 * 실제 응답에서 확인된 문장 모양을 그대로 쓴다.
 */
class KmaWarningsTest {

    private val gwangju = kmaLocationRegions(
        admin1 = "광주광역시",
        admin2 = "서구",
        city = "광주광역시",
        district = null
    )

    private val gwangjuCityInGyeonggi = kmaLocationRegions(
        admin1 = "경기도",
        admin2 = "광주시",
        city = "광주시",
        district = null
    )

    @Test
    fun normalizesProvinceAndCityNames() {
        normalizeKmaRegionName("광주광역시") shouldBe "광주"
        normalizeKmaRegionName("전라남도") shouldBe "전남"
        normalizeKmaRegionName("전남") shouldBe "전남"
        normalizeKmaRegionName("경기도") shouldBe "경기"
        normalizeKmaRegionName("안산시") shouldBe "안산"
        normalizeKmaRegionName("용인남부") shouldBe "용인"
        normalizeKmaRegionName("울산(울산서부)") shouldBe "울산"
        normalizeKmaRegionName("서구") shouldBe "서구"
    }

    @Test
    fun parsesWarningsWrittenInOneLine() {
        val warnings = parseKmaWarnings(
            "o 폭염경보 : 울산(울산서부) " +
                "o 폭염주의보 : 경기도(안산, 고양, 평택, 안성, 용인남부, 여주동남부"
        )

        warnings.size shouldBe 2
        warnings[0].title shouldBe "폭염경보"
        warnings[0].kind shouldBe "폭염"
        warnings[0].severity shouldBe AlertSeverity.SEVERE
        warnings[0].regions.single().parent shouldBe "울산"
        warnings[0].regions.single().children shouldBe listOf("울산서부")

        warnings[1].title shouldBe "폭염주의보"
        warnings[1].severity shouldBe AlertSeverity.MODERATE
        warnings[1].regions.single().parent shouldBe "경기도"
        warnings[1].regions.single().children.size shouldBe 6
    }

    @Test
    fun parsesWarningsWrittenOnLinesWithOtherBullets() {
        val warnings = parseKmaWarnings(
            """
            ○ 호우주의보 : 전라남도(곡성북부)
            ○ 대설경보 : 강원도(강릉평지, 삼척평지), 경상북도(울진평지)
            """.trimIndent()
        )

        warnings.size shouldBe 2
        warnings[0].title shouldBe "호우주의보"
        warnings[1].title shouldBe "대설경보"
        warnings[1].regions.size shouldBe 2
    }

    @Test
    fun ignoresEmptyAndReserveWarnings() {
        parseKmaWarnings("") shouldBe emptyList()
        parseKmaWarnings("o 없음") shouldBe emptyList()
        parseKmaWarnings("o 예비특보 : 전라남도(순천)") shouldBe emptyList()
    }

    @Test
    fun keepsOnlyWarningsForTheGwangjuMetropolitanCity() {
        val warnings = activeKmaWarnings(
            items = listOf(
                statusItem(
                    tmEf = "202612101800",
                    t6 = "o 폭염경보 : 광주광역시 o 호우주의보 : 전라남도(곡성북부) " +
                        "o 폭염주의보 : 경기도(광주, 하남)"
                )
            ),
            location = gwangju
        )

        warnings.size shouldBe 1
        warnings[0].title shouldBe "폭염경보"
    }

    @Test
    fun distinguishesGwangjuCityInGyeonggiFromGwangjuMetropolitanCity() {
        val warnings = activeKmaWarnings(
            items = listOf(
                statusItem(
                    tmEf = "202612101800",
                    t6 = "o 폭염경보 : 광주광역시 o 폭염주의보 : 경기도(광주, 하남)"
                )
            ),
            location = gwangjuCityInGyeonggi
        )

        warnings.size shouldBe 1
        warnings[0].title shouldBe "폭염주의보"
    }

    @Test
    fun keepsOnlyTheStrongestWarningOfSameKind() {
        val warnings = activeKmaWarnings(
            items = listOf(
                statusItem(
                    tmEf = "202612101800",
                    t6 = "o 폭염주의보 : 광주광역시 o 폭염경보 : 광주광역시"
                )
            ),
            location = gwangju
        )

        warnings.size shouldBe 1
        warnings[0].title shouldBe "폭염경보"
    }

    @Test
    fun usesTheLatestStatusItem() {
        val warnings = activeKmaWarnings(
            items = listOf(
                statusItem(tmEf = "202612101200", t6 = "o 폭염경보 : 광주광역시"),
                statusItem(tmEf = "202612101800", t6 = "o 없음")
            ),
            location = gwangju
        )

        warnings shouldBe emptyList()
    }

    @Test
    fun noWarningWhenStatusIsEmpty() {
        activeKmaWarnings(emptyList(), gwangju) shouldBe emptyList()
        activeKmaWarnings(listOf(statusItem(tmEf = "", t6 = "")), gwangju) shouldBe emptyList()
    }

    private fun statusItem(tmEf: String, t6: String) = KmaWarningStatusItem(
        tmFc = tmEf,
        tmEf = tmEf,
        t6 = t6
    )
}
