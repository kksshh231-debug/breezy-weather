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
import org.breezyweather.sources.kma.json.AirQualityItem
import org.junit.jupiter.api.Test

/**
 * 에어코리아 측정값(ppm)을 앱 단위로 환산하는지 확인한다.
 * CO는 ppm → ppb(×1000) → mg/m³ 순서로 바꿔야 1000분의 1 오류가 나지 않는다.
 */
class KmaAirQualityTest {

    @Test
    fun convertsPpmValuesIntoMicrogramsAndMilligrams() {
        val airQuality = kmaAirQuality(
            listOf(
                AirQualityItem(
                    dataTime = "2026-12-10 11:00",
                    stationName = "금호동",
                    so2Value = "0.004",
                    coValue = "0.5",
                    o3Value = "0.024",
                    no2Value = "0.030",
                    pm10Value = "25",
                    pm25Value = "12"
                )
            )
        )!!

        airQuality.pM10?.inMicrogramsPerCubicMeter shouldBe 25.0
        airQuality.pM25?.inMicrogramsPerCubicMeter shouldBe 12.0
        // CO 0.5 ppm = 572 µg/m³ = 0.572 mg/m³
        isCloseTo(airQuality.cO?.inMilligramsPerCubicMeter, 0.572) shouldBe true
        // NO₂ 0.030 ppm ≈ 56 µg/m³
        isCloseTo(airQuality.nO2?.inMicrogramsPerCubicMeter, 56.4) shouldBe true
        // O₃ 0.024 ppm ≈ 47 µg/m³
        isCloseTo(airQuality.o3?.inMicrogramsPerCubicMeter, 47.1) shouldBe true
    }

    @Test
    fun takesTheLatestMeasurement() {
        val airQuality = kmaAirQuality(
            listOf(
                AirQualityItem(dataTime = "2026-12-10 10:00", pm10Value = "80"),
                AirQualityItem(dataTime = "2026-12-10 11:00", pm10Value = "25")
            )
        )!!

        airQuality.pM10?.inMicrogramsPerCubicMeter shouldBe 25.0
    }

    private fun isCloseTo(value: Double?, expected: Double): Boolean {
        return value != null && kotlin.math.abs(value - expected) < 0.5
    }

    @Test
    fun returnsNullWhenNothingIsMeasured() {
        kmaAirQuality(emptyList()) shouldBe null
        kmaAirQuality(listOf(AirQualityItem(dataTime = "2026-12-10 11:00"))) shouldBe null
    }
}
