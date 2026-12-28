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

import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * 내장 행정구역 목록과 한글 검색을 확인한다.
 *
 * 예전 기본 검색 소스(Open-Meteo)가 빠뜨리던 `태백·삼척·춘천` 같은 시·군과,
 * `광주 서구`·`부산 해운대`처럼 시·도와 붙여 쓴 검색어가 정확한 좌표로 나오는지 본다.
 */
class KmaLocationsTest {

    private fun first(query: String): KmaPlace {
        val results = KmaLocations.search(query)
        results.shouldNotBeEmpty()
        return results.first()
    }

    private fun assertTop(query: String, province: String, name: String, latitude: Double, longitude: Double) {
        val top = first(query)
        top.province shouldBe province
        top.name shouldBe name
        (abs(top.latitude - latitude) < 0.02) shouldBe true
        (abs(top.longitude - longitude) < 0.02) shouldBe true
    }

    @Test
    fun findsCitiesAndCountiesWithoutProvinceName() {
        // 강원특별자치도
        assertTop("태백", "강원특별자치도", "태백시", 37.164097, 128.985772)
        assertTop("태백시", "강원특별자치도", "태백시", 37.164097, 128.985772)
        assertTop("삼척", "강원특별자치도", "삼척시", 37.449882, 129.165182)
        assertTop("춘천", "강원특별자치도", "춘천시", 37.882075, 127.733270)
        assertTop("강릉", "강원특별자치도", "강릉시", 37.751937, 128.875865)
        // 전남광주통합특별시
        assertTop("여수", "전남광주통합특별시", "여수시", 34.760526, 127.662257)
        assertTop("목포", "전남광주통합특별시", "목포시", 34.811518, 126.391785)
        // 경기도
        assertTop("수원", "경기도", "수원시", 37.263628, 127.028757)
    }

    @Test
    fun matchesProvinceAndCityTogether() {
        assertTop("광주 서구", "전남광주통합특별시", "서구", 35.151947, 126.890027)
        assertTop("광주서구", "전남광주통합특별시", "서구", 35.151947, 126.890027)
        assertTop("부산 해운대", "부산광역시", "해운대구", 35.163136, 129.163565)
        assertTop("강원 태백", "강원특별자치도", "태백시", 37.164097, 128.985772)
        assertTop("경기 광주", "경기도", "광주시", 37.429348, 127.255115)
    }

    @Test
    fun prefersTheMetropolitanCityForAnAmbiguousProvinceName() {
        // `광주`는 통합특별시가 먼저, 경기도 광주시가 다음에 나온다
        val results = KmaLocations.search("광주")
        results.first().name shouldBe "전남광주통합특별시"
        results.any { it.province == "경기도" && it.name == "광주시" } shouldBe true
    }

    @Test
    fun returnsEveryDistrictOfTheSameNameStartingWithSeoul() {
        val results = KmaLocations.search("중구")
        val districts = results.filter { it.name == "중구" }
        // 인천 중구는 2026년 제물포구·영종구·서해구로 나뉘었고, 광주에는 중구가 없다
        districts.size shouldBe 5
        districts.first().province shouldBe "서울특별시"
        districts.map { it.province }.toSet() shouldBe setOf(
            "서울특별시",
            "부산광역시",
            "대구광역시",
            "대전광역시",
            "울산광역시"
        )
    }

    @Test
    fun findsSubDistrictsOfCities() {
        val dongtan = first("동탄")
        dongtan.name shouldBe "동탄구"
        dongtan.province shouldBe "경기도"
        dongtan.city shouldBe "화성시"
        dongtan.level shouldBe KmaPlaceLevel.SUB_DISTRICT

        val bundang = first("성남 분당")
        bundang.name shouldBe "분당구"
        bundang.city shouldBe "성남시"
    }

    @Test
    fun coversWholeCountry() {
        // 16개 시·도 + 229개 기초자치단체 + 39개 일반구
        KmaLocations.size shouldBe 284
        KmaLocations.search("제주").first().name shouldBe "제주특별자치도"
        KmaLocations.search("세종").first().name shouldBe "세종특별자치시"
        KmaLocations.search("울릉").first().name shouldBe "울릉군"
        KmaLocations.search("신안").first().name shouldBe "신안군"
    }

    @Test
    fun mapsPlaceToKoreanAddressInfo() {
        val taebaek = KmaLocations.find("강원특별자치도", "태백시")!!
        val info = kmaAddressInfo(taebaek)
        info.countryCode shouldBe "KR"
        info.country shouldBe "대한민국"
        info.timeZoneId shouldBe "Asia/Seoul"
        info.admin1 shouldBe "강원특별자치도"
        info.city shouldBe "태백시"
        info.district shouldBe null
        info.latitude shouldBe 37.164097
        info.longitude shouldBe 128.985772

        // 일반구는 시 아래 구로 들어간다
        val dongtan = KmaLocations.find("경기도", "동탄구")!!
        val dongtanInfo = kmaAddressInfo(dongtan)
        dongtanInfo.admin1 shouldBe "경기도"
        dongtanInfo.city shouldBe "화성시"
        dongtanInfo.district shouldBe "동탄구"

        // 시·도 자체는 admin1에 들어간다
        val province = KmaLocations.find("전남광주통합특별시", "전남광주통합특별시")!!
        val provinceInfo = kmaAddressInfo(province)
        provinceInfo.admin1 shouldBe "전남광주통합특별시"
        provinceInfo.city shouldBe null
    }

    @Test
    fun returnsNothingForUnknownQuery() {
        KmaLocations.search("").size shouldBe 0
        KmaLocations.search("없는지명").size shouldBe 0
    }

    @Test
    fun findsUpperDistrictWhenDongOrRoadIsAdded() {
        listOf("광주 서구 예시동", "광주 서구 예시로 12").forEach { query ->
            val top = first(query)
            top.province shouldBe "전남광주통합특별시"
            top.name shouldBe "서구"
        }
    }

    @Test
    fun choosesCityCctvMapByRegion() {
        val gwangju = "https://www.gjtic.go.kr/cctv"
        val nationwide = "https://www.utic.go.kr/map/map.do"

        kmaCityCctvUrl("전남광주통합특별시", "서구") shouldBe gwangju
        kmaCityCctvUrl("광주광역시", null) shouldBe gwangju
        kmaCityCctvUrl(null, "광주") shouldBe gwangju
        kmaCityCctvUrl("경기도", "광주시") shouldBe nationwide
        kmaCityCctvUrl("서울특별시", "강남구") shouldBe nationwide
        kmaCityCctvUrl(null, null) shouldBe nationwide
    }

    @Test
    fun findsDistrictByMergedProvinceAliases() {
        listOf("전남광주 서구", "전남광주특별시 서구").forEach { query ->
            val top = first(query)
            top.province shouldBe "전남광주통합특별시"
            top.name shouldBe "서구"
        }
    }
}
