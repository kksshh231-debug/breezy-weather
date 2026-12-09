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

package org.breezyweather.common.source

/**
 * 이 빌드는 대한민국 기상청(KMA)·에어코리아를 주 소스로 쓰도록 정리되어 있다.
 *
 * 원래 Breezy Weather는 전 세계 수십 개 기상청 소스를 한 목록에 늘어놓기 때문에
 * 한국 위치에서 기상청을 찾기가 어렵다. 그래서 소스 선택 목록을 그리는 화면은
 * 이 필터를 거쳐, 대한민국 위치에서는 기상청과 최소한의 폴백만 노출한다.
 *
 * - 대한민국 위치: 기상청([KMA_ID]) + 폴백([FALLBACK_ID])만 노출
 * - 그 밖의 위치: 제한 없음
 *
 * DI·SourceManager의 소스 목록 자체는 건드리지 않고, 화면에 보여 줄 목록만 거른다.
 */
object KoreaSources {

    const val KMA_ID = "kma"

    /** 기상청이 지원하지 않는 기능(꽃가루·특보 등)을 채워 주는 최소 폴백. */
    const val FALLBACK_ID = "openmeteo"

    private val KOREA_SOURCE_IDS = setOf(KMA_ID, FALLBACK_ID)

    fun isKorea(countryCode: String?): Boolean {
        return countryCode != null && countryCode.trim().equals("KR", ignoreCase = true)
    }

    /**
     * 위치 편집·기본 소스 화면의 선택 목록에 이 소스를 보여 줄지.
     * 대한민국 위치가 아니면 원래대로 모두 보여 준다.
     */
    fun isVisible(sourceId: String, countryCode: String?): Boolean {
        return !isKorea(countryCode) || sourceId in KOREA_SOURCE_IDS
    }
}
