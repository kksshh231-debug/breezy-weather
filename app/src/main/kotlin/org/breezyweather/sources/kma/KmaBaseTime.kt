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

import java.util.Calendar
import java.util.Locale

/**
 * 기상청 API 발표 시각 (base_date + base_time).
 */
data class KmaBaseTime(
    val baseDate: String,
    val baseTime: String,
) {
    override fun toString(): String = "$baseDate $baseTime"
}

/**
 * 기상청 API별 발표 시각·제공 시각 규칙에 맞춰 조회할 base_date/base_time 후보를 계산한다.
 *
 * - 초단기실황(getUltraSrtNcst): 매시 정시 관측, 매시 10분 이후 제공
 * - 초단기예보(getUltraSrtFcst): 매시 30분 발표, 매시 45분 이후 제공
 * - 단기예보(getVilageFcst): 02·05·08·11·14·17·20·23시 발표, 발표 10분 이후 제공
 *
 * 기상청 서버가 발표 직후 자료를 준비하지 못해 빈 응답을 주는 경우가 있어,
 * 첫 번째 후보가 비어 있으면 이전 발표 시각으로 재시도할 수 있도록 후보를 여러 개 돌려준다.
 */
object KmaBaseTimeCalculator {

    const val ULTRA_SRT_NCST_AVAILABLE_MINUTE = 10
    const val ULTRA_SRT_FCST_AVAILABLE_MINUTE = 45
    const val VILAGE_FCST_AVAILABLE_MINUTE = 10

    val VILAGE_FCST_HOURS = listOf(2, 5, 8, 11, 14, 17, 20, 23)

    /** 초단기실황: 최신 후보부터 최대 3개 */
    fun ultraSrtNcst(now: Calendar): List<KmaBaseTime> {
        val cursor = now.truncatedToHour()
        if (now.get(Calendar.MINUTE) < ULTRA_SRT_NCST_AVAILABLE_MINUTE) {
            cursor.add(Calendar.HOUR_OF_DAY, -1)
        }
        return baseTimesGoingBack(cursor, count = 3, stepHours = 1)
    }

    /** 초단기예보: 최신 후보부터 최대 4개 (30분 발표와 정시 발표 규칙 모두 대비) */
    fun ultraSrtFcst(now: Calendar): List<KmaBaseTime> {
        val minute = now.get(Calendar.MINUTE)

        val atHalf = now.truncatedToHour().apply { set(Calendar.MINUTE, 30) }
        if (minute < ULTRA_SRT_FCST_AVAILABLE_MINUTE) {
            atHalf.add(Calendar.HOUR_OF_DAY, -1)
        }

        val atHour = now.truncatedToHour()
        if (minute < ULTRA_SRT_NCST_AVAILABLE_MINUTE) {
            atHour.add(Calendar.HOUR_OF_DAY, -1)
        }

        val candidates = mutableListOf<KmaBaseTime>()
        candidates += baseTimesGoingBack(atHalf, count = 2, stepHours = 1)
        baseTimesGoingBack(atHour, count = 2, stepHours = 1).forEach {
            if (it !in candidates) candidates += it
        }
        return candidates
    }

    /** 단기예보: 최신 후보부터 최대 3개 */
    fun vilageFcst(now: Calendar): List<KmaBaseTime> {
        val hour = now.get(Calendar.HOUR_OF_DAY)
        val minute = now.get(Calendar.MINUTE)

        val cursor = now.truncatedToHour()
        val latestHour = VILAGE_FCST_HOURS.reversed().firstOrNull { h ->
            hour > h || (hour == h && minute >= VILAGE_FCST_AVAILABLE_MINUTE)
        }
        if (latestHour == null) {
            // 00:10 이전에는 전날 23시 발표가 최신이다
            cursor.add(Calendar.DAY_OF_MONTH, -1)
            cursor.set(Calendar.HOUR_OF_DAY, VILAGE_FCST_HOURS.last())
        } else {
            cursor.set(Calendar.HOUR_OF_DAY, latestHour)
        }

        return baseTimesGoingBack(cursor, count = 3, stepHours = 3)
    }

    private fun baseTimesGoingBack(
        from: Calendar,
        count: Int,
        stepHours: Int,
    ): List<KmaBaseTime> {
        val cursor = from.clone() as Calendar
        val result = mutableListOf<KmaBaseTime>()
        repeat(count) {
            result += cursor.toBaseTime()
            cursor.add(Calendar.HOUR_OF_DAY, -stepHours)
        }
        return result
    }

    private fun Calendar.truncatedToHour(): Calendar = (clone() as Calendar).apply {
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun Calendar.toBaseTime(): KmaBaseTime {
        return KmaBaseTime(
            baseDate = String.format(
                Locale.ROOT,
                "%04d%02d%02d",
                get(Calendar.YEAR),
                get(Calendar.MONTH) + 1,
                get(Calendar.DAY_OF_MONTH)
            ),
            baseTime = String.format(
                Locale.ROOT,
                "%02d%02d",
                get(Calendar.HOUR_OF_DAY),
                get(Calendar.MINUTE)
            )
        )
    }
}
