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
import java.util.Calendar
import java.util.TimeZone

class KmaGridTest {

    @Test
    fun seoulCityHallIsGrid60And127() {
        KmaGrid.fromLatLon(37.5665, 126.9780) shouldBe KmaGridPoint(60, 127)
    }

    @Test
    fun busanIsGrid98And76() {
        KmaGrid.fromLatLon(35.1796, 129.0756) shouldBe KmaGridPoint(98, 76)
    }

    @Test
    fun daejeonIsGrid67And100() {
        KmaGrid.fromLatLon(36.3504, 127.3845) shouldBe KmaGridPoint(67, 100)
    }

    @Test
    fun incheonIsGrid55And124() {
        KmaGrid.fromLatLon(37.4563, 126.7052) shouldBe KmaGridPoint(55, 124)
    }

    @Test
    fun ulsanIsGrid102And84() {
        KmaGrid.fromLatLon(35.5384, 129.3114) shouldBe KmaGridPoint(102, 84)
    }

    @Test
    fun jejuIsGrid53And38() {
        KmaGrid.fromLatLon(33.4996, 126.5312) shouldBe KmaGridPoint(53, 38)
    }

    @Test
    fun gwangjuGeumhoDongIsGrid58And74() {
        KmaGrid.fromLatLon(35.1300, 126.8500) shouldBe KmaGridPoint(58, 74)
    }
}

class KmaBaseTimeTest {

    private fun calendarOf(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
    ): Calendar {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul"))
        calendar.clear()
        calendar.set(year, month - 1, day, hour, minute, 0)
        return calendar
    }

    @Test
    fun ultraSrtNcstUsesCurrentHourFrom10Minutes() {
        KmaBaseTimeCalculator.ultraSrtNcst(calendarOf(2026, 12, 10, 4, 44)) shouldBe listOf(
            KmaBaseTime("20261210", "0400"),
            KmaBaseTime("20261210", "0300"),
            KmaBaseTime("20261210", "0200"),
        )
    }

    @Test
    fun ultraSrtNcstFallsBackBefore10Minutes() {
        KmaBaseTimeCalculator.ultraSrtNcst(calendarOf(2026, 12, 10, 4, 5)).first() shouldBe
            KmaBaseTime("20261210", "0300")
    }

    @Test
    fun ultraSrtNcstCrossesMidnight() {
        KmaBaseTimeCalculator.ultraSrtNcst(calendarOf(2026, 12, 10, 0, 3)) shouldBe listOf(
            KmaBaseTime("20261209", "2300"),
            KmaBaseTime("20261209", "2200"),
            KmaBaseTime("20261209", "2100"),
        )
    }

    @Test
    fun ultraSrtFcstUsesPreviousHalfHourBefore45Minutes() {
        KmaBaseTimeCalculator.ultraSrtFcst(calendarOf(2026, 12, 10, 4, 44)) shouldBe listOf(
            KmaBaseTime("20261210", "0330"),
            KmaBaseTime("20261210", "0230"),
            KmaBaseTime("20261210", "0400"),
            KmaBaseTime("20261210", "0300"),
        )
    }

    @Test
    fun ultraSrtFcstUsesCurrentHalfHourFrom45Minutes() {
        KmaBaseTimeCalculator.ultraSrtFcst(calendarOf(2026, 12, 10, 4, 46)).first() shouldBe
            KmaBaseTime("20261210", "0430")
    }

    @Test
    fun vilageFcstUsesLatestAnnouncementPlus10Minutes() {
        KmaBaseTimeCalculator.vilageFcst(calendarOf(2026, 12, 10, 4, 44)) shouldBe listOf(
            KmaBaseTime("20261210", "0200"),
            KmaBaseTime("20261209", "2300"),
            KmaBaseTime("20261209", "2000"),
        )
    }

    @Test
    fun vilageFcstWaitsTenMinutesAfterAnnouncement() {
        KmaBaseTimeCalculator.vilageFcst(calendarOf(2026, 12, 10, 5, 5)).first() shouldBe
            KmaBaseTime("20261210", "0200")

        KmaBaseTimeCalculator.vilageFcst(calendarOf(2026, 12, 10, 5, 10)).first() shouldBe
            KmaBaseTime("20261210", "0500")
    }

    @Test
    fun vilageFcstBeforeFirstAnnouncementUsesPreviousDay() {
        KmaBaseTimeCalculator.vilageFcst(calendarOf(2026, 12, 10, 0, 5)) shouldBe listOf(
            KmaBaseTime("20261209", "2300"),
            KmaBaseTime("20261209", "2000"),
            KmaBaseTime("20261209", "1700"),
        )
    }
}
