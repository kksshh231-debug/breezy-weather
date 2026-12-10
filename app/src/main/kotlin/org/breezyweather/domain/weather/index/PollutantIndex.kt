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

import android.content.Context
import android.graphics.Color
import androidx.annotation.ColorInt
import androidx.annotation.StringRes
import org.breezyweather.R
import org.breezyweather.common.extensions.currentLocale
import org.breezyweather.domain.settings.SettingsManager
import org.breezyweather.unit.computing.computePollutantInUgm3FromPpb
import org.breezyweather.unit.formatting.UnitWidth
import org.breezyweather.unit.pollutant.PollutantConcentrationUnit
import org.breezyweather.unit.precipitation.PrecipitationUnit
import kotlin.math.roundToInt

/**
 * 오염물질별 대기질 지수.
 *
 * 이 포크는 유럽 Plume AQI 대신 **환경부·한국환경공단 에어코리아의 기준**을 쓴다.
 *
 * - 통합대기환경지수(CAI): 0~50 좋음 / 51~100 보통 / 101~250 나쁨 / 251~500 매우나쁨
 * - 오염물질별 농도 구간(2023년 이후 환경부 기준, 단위 µg/m³, CO는 mg/m³)
 *   - PM10: 0~30 / 31~80 / 81~150 / 151~600
 *   - PM2.5: 0~15 / 16~35 / 36~75 / 76~500
 *   - O₃: 0~0.030 / 0.031~0.090 / 0.091~0.150 / 0.151~0.600 ppm
 *   - NO₂: 0~0.030 / 0.031~0.060 / 0.061~0.200 / 0.201~2.000 ppm
 *   - SO₂: 0~0.020 / 0.021~0.050 / 0.051~0.150 / 0.151~1.000 ppm
 *   - CO: 0~2 / 3~9 / 10~15 / 16~50 ppm
 *
 * ppm으로 주어지는 기체 농도는 앱이 쓰는 µg/m³(CO는 mg/m³)로 환산한 뒤 같은 비율로
 * 지수를 계산하므로, 에어코리아가 주는 ppm 값을 그대로 넣어도 한국 기준 등급이 나온다.
 */
enum class PollutantIndex(
    val id: String,
    /** 한국 기준 농도 구간(오염물질 표시 단위). 5개 값 = 4개 등급의 경계 */
    val thresholds: List<Double>,
    val maxY: Int,
    val molecularMass: Double?,
    @StringRes val shortName: Int,
    @StringRes val voicedName: Int,
    @StringRes val fullName: Int,
    @StringRes val aboutPollutant: Int,
    @StringRes val aboutIndex: Int,
    @StringRes val sources: Int,
) {
    PM25(
        "pm25",
        listOf(0.0, 15.0, 35.0, 75.0, 500.0), // 환경부 PM2.5 기준
        75,
        null,
        R.string.air_quality_pm25,
        R.string.air_quality_pm25_voice,
        R.string.air_quality_pm25_full,
        R.string.air_quality_pm25_about,
        R.string.air_quality_pm25_index,
        R.string.air_quality_pm_sources
    ),
    PM10(
        "pm10",
        listOf(0.0, 30.0, 80.0, 150.0, 600.0), // 환경부 PM10 기준
        150,
        null,
        R.string.air_quality_pm10,
        R.string.air_quality_pm10_voice,
        R.string.air_quality_pm10_full,
        R.string.air_quality_pm10_about,
        R.string.air_quality_pm10_index,
        R.string.air_quality_pm_sources
    ),
    O3(
        "o3",
        koreanThresholdsInMicrograms(48.0, 0.000, 0.030, 0.090, 0.150, 0.600),
        294,
        48.0,
        R.string.air_quality_o3,
        R.string.air_quality_o3_voice,
        R.string.air_quality_o3_full,
        R.string.air_quality_o3_about,
        R.string.air_quality_o3_index,
        R.string.air_quality_o3_sources
    ),
    NO2(
        "no2",
        koreanThresholdsInMicrograms(46.0055, 0.000, 0.030, 0.060, 0.200, 2.000),
        376,
        46.0055,
        R.string.air_quality_no2,
        R.string.air_quality_no2_voice,
        R.string.air_quality_no2_full,
        R.string.air_quality_no2_about,
        R.string.air_quality_no2_index,
        R.string.air_quality_no2_sources
    ),
    SO2(
        "so2",
        koreanThresholdsInMicrograms(64.066, 0.000, 0.020, 0.050, 0.150, 1.000),
        393,
        64.066,
        R.string.air_quality_so2,
        R.string.air_quality_so2_voice,
        R.string.air_quality_so2_full,
        R.string.air_quality_so2_about,
        R.string.air_quality_so2_index,
        R.string.air_quality_so2_sources
    ),
    CO(
        "co",
        koreanThresholdsInMilligrams(28.01, 0.000, 2.000, 9.000, 15.000, 50.000),
        17,
        28.01,
        R.string.air_quality_co,
        R.string.air_quality_co_voice,
        R.string.air_quality_co_full,
        R.string.air_quality_co_about,
        R.string.air_quality_co_index,
        R.string.air_quality_co_sources
    ),
    ;

    companion object {
        // 통합대기환경지수(CAI) 등급 경계: 0~50 좋음, 51~100 보통, 101~250 나쁨, 251~500 매우나쁨
        val aqiThresholds = listOf(0, 51, 101, 251)

        // 농도 → 지수 선형 보간에 쓰는 지수 경계(등급 경계와 같은 자리)
        private val indexThresholds = listOf(0, 50, 100, 250, 500)

        val namesArrayId = R.array.air_quality_levels
        val descriptionsArrayId = R.array.air_quality_level_descriptions
        val harmlessExposuresArrayId = R.array.air_quality_level_harmless_exposures
        val colorsArrayId = R.array.air_quality_level_colors

        /** 보통 단계가 시작되는 지수 */
        val indexFreshAir = aqiThresholds[1]

        /** 나쁨 단계가 시작되는 지수 */
        val indexHighPollution = aqiThresholds[2]

        /** 매우나쁨 단계가 시작되는 지수(그래프·막대의 상한으로도 쓴다) */
        val indexExcessivePollution = aqiThresholds[3]

        fun getAqiToLevel(aqi: Int?): Int? {
            if (aqi == null) return null
            val level = aqiThresholds.indexOfLast { aqi >= it }
            return if (level >= 0) level else null
        }

        @ColorInt
        fun getAqiToColor(context: Context, aqi: Int?): Int {
            if (aqi == null) return Color.TRANSPARENT
            val level = getAqiToLevel(aqi)
            return if (level != null) {
                context.resources.getIntArray(colorsArrayId).getOrNull(level) ?: Color.TRANSPARENT
            } else {
                Color.TRANSPARENT
            }
        }

        fun getAqiToName(context: Context, aqi: Int?): String? {
            if (aqi == null) return null
            val level = getAqiToLevel(aqi)
            return if (level != null) context.resources.getStringArray(namesArrayId).getOrNull(level) else null
        }

        fun getAqiToDescription(context: Context, aqi: Int?): String? {
            if (aqi == null) return null
            val level = getAqiToLevel(aqi)
            return if (level != null) context.resources.getStringArray(descriptionsArrayId).getOrNull(level) else null
        }

        fun getAqiToHarmlessExposure(context: Context, aqi: Int?): String? {
            if (aqi == null) return null
            val level = getAqiToLevel(aqi)
            return if (level != null) {
                context.resources.getStringArray(harmlessExposuresArrayId).getOrNull(level)
            } else {
                null
            }
        }

        fun getUnit(pollutantIndex: PollutantIndex): PollutantConcentrationUnit {
            return if (pollutantIndex == CO) {
                PollutantConcentrationUnit.MILLIGRAM_PER_CUBIC_METER
            } else {
                PollutantConcentrationUnit.MICROGRAM_PER_CUBIC_METER
            }
        }
    }

    private fun getIndex(cp: Double, bpLo: Double, bpHi: Double, inLo: Int, inHi: Int): Int {
        // Result will be incorrect if we don’t cast to double
        return (
            (inHi.toDouble() - inLo.toDouble()) /
                (bpHi - bpLo) *
                (cp - bpLo) +
                inLo.toDouble()
            ).roundToInt()
    }

    fun getFullName(context: Context): String {
        return context.getString(
            fullName,
            if (this == PM10 || this == PM25) { // Cheating a little by using the precipitation unit
                PrecipitationUnit.MICROMETER.format(
                    context = context,
                    value = if (this == PM10) 10.0 else 2.5,
                    valueWidth = UnitWidth.LONG,
                    locale = context.currentLocale,
                    useNumberFormatter = SettingsManager.getInstance(context).useNumberFormatter,
                    useMeasureFormat = SettingsManager.getInstance(context).useMeasureFormat
                )
            } else {
                context.getString(shortName)
            }
        )
    }

    /**
     * 한국 기준 농도 구간으로 통합대기환경지수(0~500)를 계산한다.
     * 구간 안에서는 선형 보간하고, 마지막 구간(매우나쁨)을 넘으면 500에서 멈춘다.
     */
    fun getIndex(cp: Double?): Int? {
        if (cp == null) return null
        val band = thresholds.indexOfLast { cp >= it }
        if (band < 0) return null
        if (band >= thresholds.lastIndex) return indexThresholds.last()
        return getIndex(
            cp,
            thresholds[band],
            thresholds[band + 1],
            indexThresholds[band],
            indexThresholds[band + 1]
        )
    }

    fun getLevel(cp: Double?): Int? = getAqiToLevel(getIndex(cp))

    val excessivePollution = thresholds.last()

    fun getName(context: Context, cp: Double?): String? = getAqiToName(context, getIndex(cp))
    fun getDescription(context: Context, cp: Double?): String? = getAqiToDescription(context, getIndex(cp))

    @ColorInt
    fun getColor(context: Context, cp: Double?): Int = getAqiToColor(context, getIndex(cp))
}

/**
 * ppm으로 주어지는 기체 농도 구간을 앱이 쓰는 µg/m³로 환산한다.
 * (에어코리아가 주는 ppm 값을 그대로 넣어도 같은 비율로 등급이 나오게 하기 위함)
 */
private fun koreanThresholdsInMicrograms(
    molecularMass: Double,
    vararg ppm: Double,
): List<Double> {
    return ppm.map { value ->
        computePollutantInUgm3FromPpb(
            molecularMass = molecularMass,
            concentrationInPpb = value * 1000.0
        ) ?: 0.0
    }
}

/** CO처럼 mg/m³로 표시하는 기체의 ppm 구간을 mg/m³로 환산한다. */
private fun koreanThresholdsInMilligrams(
    molecularMass: Double,
    vararg ppm: Double,
): List<Double> {
    return koreanThresholdsInMicrograms(molecularMass, *ppm).map { it / 1000.0 }
}
