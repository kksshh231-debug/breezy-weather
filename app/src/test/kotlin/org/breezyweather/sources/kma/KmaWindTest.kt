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
import org.junit.jupiter.api.Test
import kotlin.math.abs

class KmaWindTest {

    private fun assertAngle(actual: Double?, expected: Double) {
        requireNotNull(actual) { "풍향 평균이 null이면 안 됩니다" }
        val diff = abs((actual - expected + 540.0) % 360.0 - 180.0)
        (diff < 1e-6) shouldBe true
    }

    @Test
    fun averagesAcrossNorth() {
        assertAngle(circularMeanDegrees(listOf(350.0, 10.0)), 0.0)
        assertAngle(circularMeanDegrees(listOf(350.0, 0.0, 10.0)), 0.0)
    }

    @Test
    fun averagesNormallyWhenNotWrapping() {
        assertAngle(circularMeanDegrees(listOf(10.0, 20.0)), 15.0)
        assertAngle(circularMeanDegrees(listOf(90.0)), 90.0)
        assertAngle(circularMeanDegrees(listOf(80.0, 100.0, 120.0)), 100.0)
    }

    @Test
    fun returnsResultInZeroTo360Range() {
        listOf(
            listOf(350.0, 10.0),
            listOf(355.0, 5.0),
            listOf(270.0, 280.0),
            listOf(0.0, 359.0)
        ).forEach { degrees ->
            val mean = circularMeanDegrees(degrees)
            (mean != null) shouldBe true
            (mean!! >= 0.0) shouldBe true
            (mean < 360.0) shouldBe true
        }
    }

    @Test
    fun returnsNullWhenEmpty() {
        circularMeanDegrees(emptyList()) shouldBe null
    }

    @Test
    fun returnsNullForOppositeDirections() {
        circularMeanDegrees(listOf(0.0, 180.0)) shouldBe null
        circularMeanDegrees(listOf(90.0, 270.0)) shouldBe null
        circularMeanDegrees(listOf(350.0, 170.0)) shouldBe null
    }
}
