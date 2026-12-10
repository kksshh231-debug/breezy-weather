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

import breezyweather.domain.weather.reference.WeatherCode
import io.kotest.matchers.shouldBe
import org.breezyweather.sources.kma.json.KmaForecastItem
import org.junit.jupiter.api.Test
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class KmaApiKeyTest {

    @Test
    fun stripsSpacesAndLineBreaksAroundKey() {
        normalizeKmaApiKey("  abc123def==  \n") shouldBe "abc123def=="
    }

    @Test
    fun stripsWhitespacePastedInTheMiddleOfKey() {
        normalizeKmaApiKey("abc12\n3def\t==") shouldBe "abc123def=="
        normalizeKmaApiKey("abc 123  def") shouldBe "abc123def"
        normalizeKmaApiKey("abc\r\n123\r\ndef") shouldBe "abc123def"
    }

    @Test
    fun returnsEmptyStringWhenKeyIsBlank() {
        normalizeKmaApiKey("") shouldBe ""
        normalizeKmaApiKey(" \n\t ") shouldBe ""
    }

    @Test
    fun keepsDecodingFormKeyAsIs() {
        normalizeKmaApiKey("abcdefghij==") shouldBe "abcdefghij=="
        // Decoding 키에 들어 있는 '+'는 그대로 둔다
        normalizeKmaApiKey("ab+cd/ef==") shouldBe "ab+cd/ef=="
    }

    @Test
    fun decodesEncodingFormKeyOnce() {
        normalizeKmaApiKey("ab%2Bcd%2Fef%3D%3D") shouldBe "ab+cd/ef=="
    }

    @Test
    fun keepsPlusSignWhenDecodingEncodingFormKey() {
        // '+'는 URLDecoder가 공백으로 바꾸므로 원래 문자로 되돌려야 한다
        normalizeKmaApiKey("ab+cd%2Fef%3D%3D") shouldBe "ab+cd/ef=="
    }

    @Test
    fun keepsKeyWithInvalidPercentSequence() {
        normalizeKmaApiKey("ab%zzcd") shouldBe "ab%zzcd"
    }
}

class KmaCurrentWeatherCodeTest {

    private val seoul = TimeZone.getTimeZone("Asia/Seoul")

    private fun item(
        category: String,
        time: String,
        value: String,
        date: String = "20261210",
    ) = KmaForecastItem(
        category = category,
        fcstDate = date,
        fcstTime = time,
        fcstValue = value
    )

    private fun millisOf(date: String, time: String): Long =
        kmaDate(date, time, seoul)!!.time

    private fun ultraForecast(
        date: String = "20261210",
        sky: String? = null,
        pty: String? = null,
        time: String = "0300",
    ): List<KmaForecastItem> = listOfNotNull(
        sky?.let { item("SKY", time, it, date) },
        pty?.let { item("PTY", time, it, date) }
    )

    @Test
    fun rainFromObservationWins() {
        resolveCurrentWeatherCode(
            ncstPty = 1,
            hourlyWeatherCode = WeatherCode.CLEAR,
            ultraSrtFcstItems = ultraForecast(sky = "1"),
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0300")
        ) shouldBe WeatherCode.RAIN
    }

    @Test
    fun snowAndSleetComeFromObservation() {
        resolveCurrentWeatherCode(
            ncstPty = 3,
            hourlyWeatherCode = null,
            ultraSrtFcstItems = emptyList(),
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0300")
        ) shouldBe WeatherCode.SNOW

        resolveCurrentWeatherCode(
            ncstPty = 2,
            hourlyWeatherCode = null,
            ultraSrtFcstItems = emptyList(),
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0300")
        ) shouldBe WeatherCode.SLEET
    }

    @Test
    fun usesHourlyCodeWhenNoPrecipitation() {
        resolveCurrentWeatherCode(
            ncstPty = 0,
            hourlyWeatherCode = WeatherCode.PARTLY_CLOUDY,
            ultraSrtFcstItems = ultraForecast(sky = "4"),
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0300")
        ) shouldBe WeatherCode.PARTLY_CLOUDY
    }

    /**
     * 예보를 요청하지 않아 시간별 예보가 없어도(wantsForecast=false) 현재 날씨 아이콘이 비면 안 된다.
     */
    @Test
    fun fallsBackToUltraSrtForecastWhenHourlyForecastIsMissing() {
        resolveCurrentWeatherCode(
            ncstPty = 0,
            hourlyWeatherCode = null,
            ultraSrtFcstItems = ultraForecast(sky = "4", pty = "0"),
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0310")
        ) shouldBe WeatherCode.CLOUDY

        resolveCurrentWeatherCode(
            ncstPty = 0,
            hourlyWeatherCode = null,
            ultraSrtFcstItems = ultraForecast(sky = "1", pty = "0"),
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0310")
        ) shouldBe WeatherCode.CLEAR
    }

    @Test
    fun ultraSrtPtyWinsOverSky() {
        resolveCurrentWeatherCode(
            ncstPty = 0,
            hourlyWeatherCode = null,
            ultraSrtFcstItems = ultraForecast(sky = "1", pty = "1"),
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0300")
        ) shouldBe WeatherCode.RAIN
    }

    @Test
    fun picksTheUltraSrtForecastSlotClosestToNow() {
        val items = ultraForecast(time = "0300", sky = "1", pty = "0") +
            ultraForecast(time = "0400", sky = "4", pty = "0")

        // 03:50은 04:00 예보가 10분 차이로 더 가깝다
        nearestUltraSrtWeatherCode(
            items = items,
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0350")
        ) shouldBe WeatherCode.CLOUDY

        nearestUltraSrtWeatherCode(
            items = items,
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0310")
        ) shouldBe WeatherCode.CLEAR
    }

    @Test
    fun ignoresItemsWithoutSkyOrPty() {
        val items = listOf(
            item("T1H", "0300", "3.1"),
            item("REH", "0300", "55")
        )
        nearestUltraSrtWeatherCode(
            items = items,
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0300")
        ) shouldBe null
    }

    @Test
    fun returnsNullWhenNothingIsKnown() {
        resolveCurrentWeatherCode(
            ncstPty = 0,
            hourlyWeatherCode = null,
            ultraSrtFcstItems = emptyList(),
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0300")
        ) shouldBe null

        resolveCurrentWeatherCode(
            ncstPty = null,
            hourlyWeatherCode = null,
            ultraSrtFcstItems = emptyList(),
            timeZone = seoul,
            nowMillis = millisOf("20261210", "0300")
        ) shouldBe null
    }

    @Test
    fun skyAndPtyMapToWeatherCodes() {
        kmaWeatherCode(pty = 1, sky = null) shouldBe WeatherCode.RAIN
        kmaWeatherCode(pty = 4, sky = null) shouldBe WeatherCode.RAIN
        kmaWeatherCode(pty = 5, sky = null) shouldBe WeatherCode.RAIN
        kmaWeatherCode(pty = 2, sky = null) shouldBe WeatherCode.SLEET
        kmaWeatherCode(pty = 6, sky = null) shouldBe WeatherCode.SLEET
        kmaWeatherCode(pty = 3, sky = null) shouldBe WeatherCode.SNOW
        kmaWeatherCode(pty = 7, sky = null) shouldBe WeatherCode.SNOW
        kmaWeatherCode(pty = 0, sky = 1) shouldBe WeatherCode.CLEAR
        kmaWeatherCode(pty = 0, sky = 3) shouldBe WeatherCode.PARTLY_CLOUDY
        kmaWeatherCode(pty = 0, sky = 4) shouldBe WeatherCode.CLOUDY
        kmaWeatherCode(pty = null, sky = null) shouldBe null
    }

    @Test
    fun forecastTimeIsParsedInLocationTimeZone() {
        val parsed = kmaDate("20261210", "0300", seoul)!!.time
        val now = millisOf("20261210", "0300")
        val diffMinutes = TimeUnit.MILLISECONDS.toMinutes(now - parsed)
        diffMinutes shouldBe 0
    }
}
