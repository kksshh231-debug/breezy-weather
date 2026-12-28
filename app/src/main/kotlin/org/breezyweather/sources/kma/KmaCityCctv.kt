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

private const val GWANGJU_CCTV_URL = "https://www.gjtic.go.kr/cctv"
private const val NATIONWIDE_CCTV_URL = "https://www.utic.go.kr/map/map.do"

/**
 * 시내 교차로 CCTV 지도 주소. 광주·전남광주는 광주교통정보센터, 그 밖은 도시교통정보센터(UTIC).
 * 경기도 `광주시`는 광주로 보지 않는다.
 */
internal fun kmaCityCctvUrl(admin1: String?, city: String?): String {
    val province = admin1?.trim().orEmpty()
    val isGwangju = when {
        province.startsWith("경기") -> false
        province.startsWith("전남광주") || isGwangjuName(province) -> true
        else -> isGwangjuName(city?.trim().orEmpty())
    }
    return if (isGwangju) GWANGJU_CCTV_URL else NATIONWIDE_CCTV_URL
}

private fun isGwangjuName(name: String): Boolean =
    name == "광주" || name == "광주광역시" || name.equals("Gwangju", ignoreCase = true)
