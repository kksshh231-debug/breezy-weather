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

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * 기상청 동네예보 격자 좌표 (5 km 간격).
 */
data class KmaGridPoint(
    val nx: Int,
    val ny: Int,
)

/**
 * 위경도를 기상청 동네예보 격자(nx, ny)로 변환한다.
 *
 * 기상청 「단기예보 조회서비스」 활용가이드의 Lambert Conformal Conic 투영
 * (dfs_xy_conv) 공식을 그대로 옮겼다.
 * - 지구 반경 6371.00877 km, 격자 간격 5 km
 * - 표준 위도 30°, 60°, 기준점 경도 126°, 위도 38°, 기준점 격자 X 43, Y 136
 *
 * 검증값: 서울시청(37.5665, 126.9780) → 60, 127 / 부산(35.1796, 129.0756) → 98, 76
 */
object KmaGrid {

    private const val EARTH_RADIUS_KM = 6371.00877
    private const val GRID_KM = 5.0

    private const val SLAT1_DEG = 30.0
    private const val SLAT2_DEG = 60.0
    private const val OLON_DEG = 126.0
    private const val OLAT_DEG = 38.0
    private const val XO = 43.0
    private const val YO = 136.0

    private const val DEG_TO_RAD = PI / 180.0

    private val re = EARTH_RADIUS_KM / GRID_KM
    private val slat1 = SLAT1_DEG * DEG_TO_RAD
    private val slat2 = SLAT2_DEG * DEG_TO_RAD
    private val olon = OLON_DEG * DEG_TO_RAD
    private val olat = OLAT_DEG * DEG_TO_RAD

    /** 투영 계수 */
    private val sn: Double = run {
        val first = tan(PI * 0.25 + slat2 * 0.5) / tan(PI * 0.25 + slat1 * 0.5)
        ln(cos(slat1) / cos(slat2)) / ln(first)
    }

    private val sf: Double = run {
        val base = tan(PI * 0.25 + slat1 * 0.5)
        base.pow(sn) * cos(slat1) / sn
    }

    private val ro: Double = run {
        val base = tan(PI * 0.25 + olat * 0.5)
        re * sf / base.pow(sn)
    }

    /**
     * @throws IllegalArgumentException 위경도가 범위를 벗어난 경우
     */
    fun fromLatLon(latitude: Double, longitude: Double): KmaGridPoint {
        require(latitude in -90.0..90.0) { "Latitude out of range: $latitude" }
        require(longitude in -180.0..180.0) { "Longitude out of range: $longitude" }

        val ra = re * sf / tan(PI * 0.25 + latitude * DEG_TO_RAD * 0.5).pow(sn)

        var theta = longitude * DEG_TO_RAD - olon
        if (theta > PI) theta -= 2.0 * PI
        if (theta < -PI) theta += 2.0 * PI
        theta *= sn

        val nx = floor(ra * sin(theta) + XO + 0.5).toInt()
        val ny = floor(ro - ra * cos(theta) + YO + 0.5).toInt()

        return KmaGridPoint(nx = nx, ny = ny)
    }
}
