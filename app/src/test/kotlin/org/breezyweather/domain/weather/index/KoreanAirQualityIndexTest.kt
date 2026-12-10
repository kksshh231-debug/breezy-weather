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

package org.breezyweather.domain.weather.index

import breezyweather.domain.weather.model.AirQuality
import io.kotest.matchers.shouldBe
import org.breezyweather.domain.weather.model.getIndex
import org.breezyweather.unit.pollutant.PollutantConcentration.Companion.microgramsPerCubicMeter
import org.junit.jupiter.api.Test

/**
 * 한국 환경부·에어코리아 기준(통합대기환경지수)으로 등급이 나오는지 확인한다.
 *
 * 기존 Plume AQI 기준에서는 NO₂ 0.030 ppm(56 µg/m³)·O₃ 0.024 ppm이 '나쁨'으로 나왔지만,
 * 한국 기준에서는 둘 다 '좋음'(지수 50 이하)이어야 한다.
 */
class KoreanAirQualityIndexTest {

    /** 0.030 ppm × 1000 ppb × 46.0055 / 24.47 ≈ 56.4 µg/m³ */
    private val no2AtKoreanGoodLimit = 56.0.microgramsPerCubicMeter

    /** 0.024 ppm × 1000 ppb × 48 / 24.47 ≈ 47.1 µg/m³ */
    private val o3AtGoodLevel = 47.0.microgramsPerCubicMeter

    @Test
    fun goodLevelForKoreanReferenceValues() {
        val airQuality = AirQuality(
            pM10 = 4.0.microgramsPerCubicMeter,
            pM25 = 1.0.microgramsPerCubicMeter,
            nO2 = no2AtKoreanGoodLimit,
            o3 = o3AtGoodLevel
        )

        // 가장 나쁜 값이 NO₂의 경계값(지수 50)이라 통합지수는 50, 등급은 '좋음'(0단계)
        airQuality.getIndex() shouldBe 50
        PollutantIndex.getAqiToLevel(airQuality.getIndex()) shouldBe 0
    }

    @Test
    fun pm10BreakpointsFollowKoreanStandard() {
        PollutantIndex.PM10.getIndex(0.0) shouldBe 0
        PollutantIndex.PM10.getIndex(30.0) shouldBe 50
        PollutantIndex.PM10.getIndex(31.0) shouldBe 51
        PollutantIndex.PM10.getIndex(80.0) shouldBe 100
        PollutantIndex.PM10.getIndex(150.0) shouldBe 250
        PollutantIndex.PM10.getIndex(151.0) shouldBe 251
        PollutantIndex.PM10.getIndex(600.0) shouldBe 500
        // 구간을 한참 넘어도 지수는 500에서 멈춘다
        PollutantIndex.PM10.getIndex(1500.0) shouldBe 500
    }

    @Test
    fun pm25BreakpointsFollowKoreanStandard() {
        PollutantIndex.PM25.getIndex(15.0) shouldBe 50
        PollutantIndex.PM25.getIndex(16.0) shouldBe 53
        PollutantIndex.PM25.getIndex(35.0) shouldBe 100
        PollutantIndex.PM25.getIndex(75.0) shouldBe 250
    }

    @Test
    fun gasBreakpointsFollowKoreanStandardInMicrograms() {
        // O₃ 0.030 ppm = 58.9 µg/m³, 0.090 ppm = 176.6 µg/m³
        PollutantIndex.O3.getIndex(58.0) shouldBe 49
        PollutantIndex.O3.getIndex(59.0) shouldBe 50
        PollutantIndex.O3.getIndex(176.0) shouldBe 100
        // NO₂ 0.060 ppm = 112.8 µg/m³
        PollutantIndex.NO2.getIndex(113.0) shouldBe 100
    }

    @Test
    fun coIsComparedInMilligramsPerCubicMeter() {
        // CO 2 ppm = 2.289 mg/m³. 좋음/보통 경계 바로 아래·위
        PollutantIndex.CO.getIndex(2.28) shouldBe 50
        PollutantIndex.CO.getIndex(2.29) shouldBe 50
        // 1 mg/m³ ≈ 0.87 ppm → 좋음 구간 안(지수 20대)
        PollutantIndex.CO.getIndex(1.0) shouldBe 22
        PollutantIndex.CO.getIndex(0.5) shouldBe 11
    }

    @Test
    fun levelsUseFourKoreanCategories() {
        PollutantIndex.getAqiToLevel(null) shouldBe null
        PollutantIndex.getAqiToLevel(0) shouldBe 0
        PollutantIndex.getAqiToLevel(50) shouldBe 0
        PollutantIndex.getAqiToLevel(51) shouldBe 1
        PollutantIndex.getAqiToLevel(100) shouldBe 1
        PollutantIndex.getAqiToLevel(101) shouldBe 2
        PollutantIndex.getAqiToLevel(250) shouldBe 2
        PollutantIndex.getAqiToLevel(251) shouldBe 3
        PollutantIndex.getAqiToLevel(500) shouldBe 3
    }

    @Test
    fun overallIndexTakesTheWorstPollutant() {
        val airQuality = AirQuality(
            pM10 = 120.0.microgramsPerCubicMeter, // 나쁨(지수 100~250)
            pM25 = 10.0.microgramsPerCubicMeter,
            nO2 = no2AtKoreanGoodLimit,
            o3 = o3AtGoodLevel
        )

        airQuality.getIndex() shouldBe 186 // (120-80)/(150-80)*150+100
        PollutantIndex.getAqiToLevel(airQuality.getIndex()) shouldBe 2
    }
}
