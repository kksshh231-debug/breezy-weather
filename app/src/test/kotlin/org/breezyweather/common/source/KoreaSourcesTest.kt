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

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/**
 * 소스 선택 목록 필터: 대한민국 위치에서만 기상청(+폴백)만 보이게 한다.
 */
class KoreaSourcesTest {

    @Test
    fun koreaIsDetectedRegardlessOfCaseAndSpaces() {
        KoreaSources.isKorea("KR") shouldBe true
        KoreaSources.isKorea("kr") shouldBe true
        KoreaSources.isKorea(" KR ") shouldBe true
        KoreaSources.isKorea("JP") shouldBe false
        KoreaSources.isKorea("") shouldBe false
        KoreaSources.isKorea(null) shouldBe false
    }

    @Test
    fun koreanLocationOnlySeesKmaAndFallback() {
        KoreaSources.isVisible("kma", "KR") shouldBe true
        KoreaSources.isVisible("openmeteo", "KR") shouldBe true
        KoreaSources.isVisible("accu", "KR") shouldBe false
        KoreaSources.isVisible("jma", "KR") shouldBe false
        KoreaSources.isVisible("cwa", "KR") shouldBe false
        KoreaSources.isVisible("dwd", "KR") shouldBe false
    }

    @Test
    fun otherCountriesKeepEverySource() {
        KoreaSources.isVisible("accu", "JP") shouldBe true
        KoreaSources.isVisible("jma", "JP") shouldBe true
        KoreaSources.isVisible("kma", "JP") shouldBe true
        KoreaSources.isVisible("accu", null) shouldBe true
    }
}
