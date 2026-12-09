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

import kotlin.math.cos
import kotlin.math.sqrt

/**
 * 에어코리아 「시·도별 실시간 측정정보」가 요구하는 시·도 이름을 좌표로 판별한다.
 *
 * 겹치는 지역(광주/전남, 대구/경북, 서울/경기, 세종/충남 등)은
 * 면적이 작은 시·도를 먼저 검사해 잘못 분류되지 않게 한다.
 */
object AirKoreaSido {

    private data class Region(
        val name: String,
        val minLatitude: Double,
        val maxLatitude: Double,
        val minLongitude: Double,
        val maxLongitude: Double,
    ) {
        val centerLatitude: Double get() = (minLatitude + maxLatitude) / 2.0
        val centerLongitude: Double get() = (minLongitude + maxLongitude) / 2.0
    }

    private val regions = listOf(
        Region("세종", 36.40, 36.75, 127.10, 127.45),
        Region("광주", 35.04, 35.28, 126.65, 127.02),
        Region("대전", 36.18, 36.52, 127.24, 127.58),
        Region("대구", 35.58, 36.02, 128.33, 128.82),
        Region("울산", 35.30, 35.75, 128.95, 129.50),
        Region("서울", 37.42, 37.71, 126.73, 127.19),
        Region("인천", 37.15, 37.90, 126.10, 126.85),
        Region("부산", 34.95, 35.40, 128.85, 129.35),
        Region("제주", 32.95, 34.05, 126.05, 127.05),
        Region("충북", 35.95, 37.20, 127.20, 128.70),
        Region("충남", 35.90, 37.15, 125.85, 127.35),
        Region("전북", 35.25, 36.20, 126.25, 127.65),
        Region("경남", 34.45, 35.65, 127.45, 129.35),
        Region("경기", 36.85, 38.35, 126.30, 127.90),
        Region("강원", 37.00, 38.70, 127.35, 129.45),
        Region("경북", 35.45, 37.15, 127.45, 130.05),
        Region("전남", 33.90, 35.55, 124.80, 127.90),
    )

    private const val FALLBACK = "서울"

    /**
     * @return 에어코리아 시·도 이름(서울, 부산, …). 대한민국 밖 좌표면 가장 가까운 시·도로 근사한다.
     */
    fun resolve(latitude: Double, longitude: Double): String {
        regions.firstOrNull {
            latitude in it.minLatitude..it.maxLatitude &&
                longitude in it.minLongitude..it.maxLongitude
        }?.let { return it.name }

        return regions.minByOrNull {
            distanceSquared(latitude, longitude, it.centerLatitude, it.centerLongitude)
        }?.name ?: FALLBACK
    }

    private fun distanceSquared(
        latitude1: Double,
        longitude1: Double,
        latitude2: Double,
        longitude2: Double,
    ): Double {
        val x = (longitude1 - longitude2) * cos(Math.toRadians((latitude1 + latitude2) / 2.0))
        val y = latitude1 - latitude2
        return x * x + y * y
    }

    /** 두 좌표 사이 거리(km). 측정소를 고를 때 쓴다. */
    fun distanceKm(
        latitude1: Double,
        longitude1: Double,
        latitude2: Double,
        longitude2: Double,
    ): Double {
        val lat1 = Math.toRadians(latitude1)
        val lat2 = Math.toRadians(latitude2)
        val deltaLat = lat2 - lat1
        val deltaLon = Math.toRadians(longitude2 - longitude1)
        val a = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2) +
            Math.cos(lat1) * Math.cos(lat2) * Math.sin(deltaLon / 2) * Math.sin(deltaLon / 2)
        return 6371.0 * 2.0 * Math.atan2(sqrt(a), sqrt(1 - a))
    }
}
