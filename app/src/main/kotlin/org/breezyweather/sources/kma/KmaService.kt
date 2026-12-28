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

import android.content.Context
import breezyweather.domain.location.model.Location
import breezyweather.domain.location.model.LocationAddressInfo
import breezyweather.domain.source.SourceContinent
import breezyweather.domain.source.SourceFeature
import breezyweather.domain.weather.model.AirQuality
import breezyweather.domain.weather.model.Alert
import breezyweather.domain.weather.model.Precipitation
import breezyweather.domain.weather.model.PrecipitationProbability
import breezyweather.domain.weather.model.Wind
import breezyweather.domain.weather.reference.WeatherCode
import breezyweather.domain.weather.wrappers.AirQualityWrapper
import breezyweather.domain.weather.wrappers.CurrentWrapper
import breezyweather.domain.weather.wrappers.DailyWrapper
import breezyweather.domain.weather.wrappers.HalfDayWrapper
import breezyweather.domain.weather.wrappers.HourlyWrapper
import breezyweather.domain.weather.wrappers.TemperatureWrapper
import breezyweather.domain.weather.wrappers.WeatherWrapper
import dagger.hilt.android.qualifiers.ApplicationContext
import io.reactivex.rxjava3.core.Observable
import org.breezyweather.R
import org.breezyweather.common.exceptions.ApiKeyMissingException
import org.breezyweather.common.exceptions.ApiLimitReachedException
import org.breezyweather.common.exceptions.ApiUnauthorizedException
import org.breezyweather.common.exceptions.InvalidOrIncompleteDataException
import org.breezyweather.common.exceptions.LocationSearchException
import org.breezyweather.common.extensions.code
import org.breezyweather.common.extensions.currentLocale
import org.breezyweather.common.extensions.getCountryName
import org.breezyweather.common.preference.EditTextPreference
import org.breezyweather.common.preference.Preference
import org.breezyweather.common.source.ConfigurableSource
import org.breezyweather.common.source.HttpSource
import org.breezyweather.common.source.LocationParametersSource
import org.breezyweather.common.source.LocationSearchSource
import org.breezyweather.common.source.WeatherSource
import org.breezyweather.common.source.WeatherSource.Companion.PRIORITY_HIGHEST
import org.breezyweather.common.source.WeatherSource.Companion.PRIORITY_NONE
import org.breezyweather.domain.settings.SourceConfigStore
import org.breezyweather.sources.kma.json.AirQualityItem
import org.breezyweather.sources.kma.json.AirStationItem
import org.breezyweather.sources.kma.json.KmaForecastItem
import org.breezyweather.sources.kma.json.KmaForecastResponse
import org.breezyweather.sources.kma.json.requireItems
import org.breezyweather.sources.openmeteo.OpenMeteoGeocodingApi
import org.breezyweather.unit.computing.computePollutantInUgm3FromPpb
import org.breezyweather.unit.pollutant.PollutantConcentration.Companion.microgramsPerCubicMeter
import org.breezyweather.unit.pollutant.PollutantConcentration.Companion.milligramsPerCubicMeter
import org.breezyweather.unit.precipitation.Precipitation.Companion.millimeters
import org.breezyweather.unit.ratio.Ratio.Companion.percent
import org.breezyweather.unit.speed.Speed.Companion.metersPerSecond
import org.breezyweather.unit.temperature.Temperature.Companion.celsius
import retrofit2.HttpException
import retrofit2.Retrofit
import java.net.URLDecoder
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Named

/**
 * 기상청(KMA) 단기예보 조회서비스와 에어코리아 대기오염정보를 직접 사용하는 소스.
 *
 * - 현재 날씨: 초단기실황(getUltraSrtNcst)
 * - 시간별 예보: 단기예보(getVilageFcst) + 앞 6시간은 초단기예보(getUltraSrtFcst)로 보정
 * - 일별 예보: 단기예보를 하루 단위로 묶어서 구성
 * - 대기질: 에어코리아 측정소별/시·도별 실시간 측정정보
 *
 * 공공데이터포털 인증키는 한 계정의 인증키가 신청한 모든 서비스에 쓰이므로
 * 기상청 키 하나로 대기질까지 동작하고, 필요하면 에어코리아 키를 따로 넣을 수 있다.
 */
class KmaService @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("JsonClient") client: Retrofit.Builder,
) : HttpSource(), WeatherSource, ConfigurableSource, LocationParametersSource, LocationSearchSource {

    override val id = SOURCE_ID

    override val name by lazy {
        if (isKoreanLocale) {
            "기상청 (대한민국)"
        } else {
            "KMA (${context.currentLocale.getCountryName("KR")})"
        }
    }

    override val continent = SourceContinent.ASIA

    override val privacyPolicyUrl = "https://www.data.go.kr/"

    private val isKoreanLocale: Boolean
        get() = context.currentLocale.code.startsWith("ko")

    private val weatherAttribution by lazy {
        if (isKoreanLocale) "기상청 단기예보" else "Korea Meteorological Administration"
    }

    private val airQualityAttribution by lazy {
        if (isKoreanLocale) "에어코리아 대기오염정보" else "AirKorea"
    }

    private val alertAttribution by lazy {
        if (isKoreanLocale) "기상청 기상특보" else "Korea Meteorological Administration"
    }

    override val supportedFeatures = mapOf(
        SourceFeature.FORECAST to weatherAttribution,
        SourceFeature.CURRENT to weatherAttribution,
        SourceFeature.AIR_QUALITY to airQualityAttribution,
        SourceFeature.ALERT to alertAttribution
    )

    override val attributionLinks = mapOf(
        "기상청" to "https://www.kma.go.kr/",
        "기상특보" to "https://www.weather.go.kr/w/weather/warning/status.do",
        "에어코리아" to "https://www.airkorea.or.kr/",
        "공공데이터포털" to "https://www.data.go.kr/"
    )

    private val mKmaApi: KmaApi by lazy {
        client.baseUrl(BASE_URL).build().create(KmaApi::class.java)
    }

    override fun isFeatureSupportedForLocation(
        location: Location,
        feature: SourceFeature,
    ): Boolean {
        return location.countryCode.equals("KR", ignoreCase = true)
    }

    override fun getFeaturePriorityForLocation(
        location: Location,
        feature: SourceFeature,
    ): Int {
        return when {
            isFeatureSupportedForLocation(location, feature) -> {
                if (feature == SourceFeature.AIR_QUALITY && resolvedAirQualityApiKey().isEmpty()) {
                    PRIORITY_NONE
                } else {
                    PRIORITY_HIGHEST
                }
            }

            else -> PRIORITY_NONE
        }
    }

    override fun requestWeather(
        context: Context,
        location: Location,
        requestedFeatures: List<SourceFeature>,
    ): Observable<WeatherWrapper> {
        val kmaApiKey = resolvedWeatherApiKey()
        if (kmaApiKey.isEmpty()) {
            return Observable.error(ApiKeyMissingException())
        }

        val grid = KmaGrid.fromLatLon(location.latitude, location.longitude)
        val timeZone = location.timeZone
        val now = Calendar.getInstance(timeZone)
        val failedFeatures = mutableMapOf<SourceFeature, Throwable>()

        val wantsForecast = SourceFeature.FORECAST in requestedFeatures
        val wantsCurrent = SourceFeature.CURRENT in requestedFeatures
        val wantsAirQuality = SourceFeature.AIR_QUALITY in requestedFeatures
        val wantsAlerts = SourceFeature.ALERT in requestedFeatures

        val ncst: Observable<List<KmaForecastItem>> = if (wantsCurrent) {
            fetchForecast(
                kmaApiKey,
                failedFeatures,
                SourceFeature.CURRENT,
                grid,
                KmaBaseTimeCalculator.ultraSrtNcst(now)
            ) { base ->
                mKmaApi.getUltraSrtNcst(
                    serviceKey = kmaApiKey,
                    pageNo = 1,
                    numOfRows = 60,
                    dataType = "JSON",
                    baseDate = base.baseDate,
                    baseTime = base.baseTime,
                    nx = grid.nx,
                    ny = grid.ny
                )
            }
        } else {
            Observable.just(emptyList())
        }

        val ultraSrtFcst: Observable<List<KmaForecastItem>> = if (wantsForecast || wantsCurrent) {
            fetchForecast(
                kmaApiKey,
                failedFeatures,
                SourceFeature.FORECAST,
                grid,
                KmaBaseTimeCalculator.ultraSrtFcst(now)
            ) { base ->
                mKmaApi.getUltraSrtFcst(
                    serviceKey = kmaApiKey,
                    pageNo = 1,
                    numOfRows = 200,
                    dataType = "JSON",
                    baseDate = base.baseDate,
                    baseTime = base.baseTime,
                    nx = grid.nx,
                    ny = grid.ny
                )
            }
        } else {
            Observable.just(emptyList())
        }

        val vilageFcst: Observable<List<KmaForecastItem>> = if (wantsForecast) {
            fetchForecast(
                kmaApiKey,
                failedFeatures,
                SourceFeature.FORECAST,
                grid,
                KmaBaseTimeCalculator.vilageFcst(now)
            ) { base ->
                mKmaApi.getVilageFcst(
                    serviceKey = kmaApiKey,
                    pageNo = 1,
                    numOfRows = 1000,
                    dataType = "JSON",
                    baseDate = base.baseDate,
                    baseTime = base.baseTime,
                    nx = grid.nx,
                    ny = grid.ny
                )
            }
        } else {
            Observable.just(emptyList())
        }

        val airQuality: Observable<AirResult> = if (wantsAirQuality) {
            fetchAirQuality(location, failedFeatures)
        } else {
            Observable.just(AirResult())
        }

        val alerts: Observable<List<Alert>> = if (wantsAlerts) {
            fetchAlerts(kmaApiKey, location)
        } else {
            Observable.just(emptyList())
        }

        return Observable.zip(ncst, ultraSrtFcst, vilageFcst, airQuality, alerts) {
                ncstItems,
                ultraItems,
                vilageItems,
                air,
                alertItems,
            ->
            val hourlyForecast = if (wantsForecast) {
                getHourlyForecast(location, vilageItems, ultraItems)
            } else {
                null
            }

            WeatherWrapper(
                current = if (wantsCurrent) {
                    getCurrent(location, now, ncstItems, hourlyForecast, ultraItems, failedFeatures)
                } else {
                    null
                },
                hourlyForecast = hourlyForecast,
                dailyForecast = if (wantsForecast) {
                    getDailyForecast(location, vilageItems, hourlyForecast, failedFeatures)
                } else {
                    null
                },
                airQuality = air.wrapper,
                // 특보를 요청하지 않은 새로고침에서는 null로 두어 저장된 특보를 지우지 않는다
                alertList = if (wantsAlerts) alertItems else null,
                failedFeatures = failedFeatures
            )
        }
    }

    /* ------------------------------------------------------------------ */
    /* 기상특보                                                           */
    /* ------------------------------------------------------------------ */

    /**
     * 기상청 특보현황(getPwnStatus)에서 지금 발효 중인 특보만 골라 온다.
     *
     * - 특보가 없으면 빈 목록을 돌려준다.
     * - 아직 「기상청_기상특보 조회서비스」를 활용신청하지 않아 401/403이 나거나,
     *   응답 형식이 예상과 달라도 오류를 올리지 않고 조용히 빈 목록으로 넘어간다.
     *   (특보를 못 받았다고 새로고침 오류 팝업이 뜨면 안 된다)
     */
    private fun fetchAlerts(
        apiKey: String,
        location: Location,
    ): Observable<List<Alert>> {
        val names = kmaLocationRegions(
            admin1 = location.admin1,
            admin2 = location.admin2,
            city = location.city,
            district = location.district
        )
        return mKmaApi.getWrnStatus(
            serviceKey = apiKey,
            pageNo = 1,
            numOfRows = 100,
            dataType = "JSON"
        ).map { response ->
            kmaWarningAlerts(
                items = response.requireItems(),
                location = names,
                timeZone = location.timeZone
            )
        }.onErrorReturn {
            emptyList()
        }
    }

    /* ------------------------------------------------------------------ */
    /* 초단기실황 / 초단기예보 / 단기예보 조회                              */
    /* ------------------------------------------------------------------ */

    private fun fetchForecast(
        apiKey: String,
        failedFeatures: MutableMap<SourceFeature, Throwable>,
        feature: SourceFeature,
        grid: KmaGridPoint,
        bases: List<KmaBaseTime>,
        request: (KmaBaseTime) -> Observable<KmaForecastResponse>,
    ): Observable<List<KmaForecastItem>> {
        return withBaseTimeFallback(
            candidates = bases,
            request = { base -> request(base).map { it.requireItems() } },
            isEmpty = { it.isEmpty() }
        ).onErrorResumeNext { error ->
            failedFeatures[feature] = error.toSourceException()
            Observable.just(emptyList())
        }
    }

    /**
     * 기상청 서버가 발표 직후 자료를 아직 만들지 못한 경우(빈 응답) 이전 발표 시각으로 재시도한다.
     */
    private fun <T : Any> withBaseTimeFallback(
        candidates: List<KmaBaseTime>,
        request: (KmaBaseTime) -> Observable<T>,
        isEmpty: (T) -> Boolean,
    ): Observable<T> {
        val head = candidates.firstOrNull()
            ?: return Observable.error(InvalidOrIncompleteDataException())
        val rest = candidates.drop(1)

        return request(head).flatMap { result ->
            when {
                !isEmpty(result) -> Observable.just(result)
                rest.isEmpty() -> Observable.error(InvalidOrIncompleteDataException())
                else -> withBaseTimeFallback(rest, request, isEmpty)
            }
        }
    }

    /* ------------------------------------------------------------------ */
    /* 현재 날씨                                                          */
    /* ------------------------------------------------------------------ */

    private fun getCurrent(
        location: Location,
        now: Calendar,
        ncstItems: List<KmaForecastItem>,
        hourlyForecast: List<HourlyWrapper>?,
        ultraSrtFcstItems: List<KmaForecastItem>,
        failedFeatures: MutableMap<SourceFeature, Throwable>,
    ): CurrentWrapper? {
        val nearestHourly = hourlyForecast?.minByOrNull {
            kotlin.math.abs(it.date.time - now.timeInMillis)
        }

        if (ncstItems.isEmpty()) {
            // 실황이 없으면 시간별 예보, 그것도 없으면 초단기예보의 SKY/PTY로 대신한다
            val fallbackCode = resolveCurrentWeatherCode(
                ncstPty = null,
                hourlyWeatherCode = nearestHourly?.weatherCode,
                ultraSrtFcstItems = ultraSrtFcstItems,
                timeZone = location.timeZone,
                nowMillis = now.timeInMillis
            )
            if (nearestHourly == null && fallbackCode == null) {
                failedFeatures[SourceFeature.CURRENT] = InvalidOrIncompleteDataException()
                return null
            }
            return CurrentWrapper(
                weatherCode = fallbackCode,
                temperature = nearestHourly?.temperature,
                wind = nearestHourly?.wind,
                relativeHumidity = nearestHourly?.relativeHumidity,
                cloudCover = nearestHourly?.cloudCover
            )
        }

        val values = ncstItems.associate { it.category to it.value }
        val weatherCode = resolveCurrentWeatherCode(
            ncstPty = values["PTY"]?.toIntOrNull(),
            hourlyWeatherCode = nearestHourly?.weatherCode,
            ultraSrtFcstItems = ultraSrtFcstItems,
            timeZone = location.timeZone,
            nowMillis = now.timeInMillis
        )

        return CurrentWrapper(
            weatherCode = weatherCode,
            temperature = TemperatureWrapper(
                temperature = values["T1H"]?.toDoubleOrNull()?.celsius
            ),
            wind = Wind(
                degree = values["VEC"]?.toDoubleOrNull()?.takeIf { it >= 0.0 },
                speed = values["WSD"]?.toDoubleOrNull()?.takeIf { it >= 0.0 }?.metersPerSecond
            ),
            relativeHumidity = values["REH"]?.toDoubleOrNull()?.percent
        )
    }

    /* ------------------------------------------------------------------ */
    /* 시간별 예보                                                        */
    /* ------------------------------------------------------------------ */

    private fun getHourlyForecast(
        location: Location,
        vilageFcst: List<KmaForecastItem>,
        ultraSrtFcst: List<KmaForecastItem>,
    ): List<HourlyWrapper>? {
        if (vilageFcst.isEmpty() && ultraSrtFcst.isEmpty()) return null

        val valuesByTime = mutableMapOf<String, MutableMap<String, String>>()

        vilageFcst.forEach { item ->
            if (item.fcstDate.isNotEmpty() && item.fcstTime.isNotEmpty() && item.category.isNotEmpty()) {
                valuesByTime.getOrPut(item.fcstDate + item.fcstTime) { mutableMapOf() }[item.category] = item.fcstValue
            }
        }

        // 초단기예보는 30분 간격이므로 정시 값만 단기예보 위에 덮어써 앞 6시간을 더 정확하게 만든다
        ultraSrtFcst.forEach { item ->
            if (item.fcstTime.endsWith("00") &&
                item.fcstDate.isNotEmpty() &&
                item.fcstTime.isNotEmpty() &&
                item.category.isNotEmpty()
            ) {
                valuesByTime.getOrPut(item.fcstDate + item.fcstTime) { mutableMapOf() }[item.category] = item.fcstValue
            }
        }

        val timeZone = location.timeZone
        return valuesByTime
            .mapNotNull { (key, values) ->
                if (key.length < 12) return@mapNotNull null
                val date = dateFrom(key.substring(0, 8), key.substring(8, 12), timeZone)
                    ?: return@mapNotNull null

                HourlyWrapper(
                    date = date,
                    weatherCode = weatherCodeFromPty(
                        values["PTY"]?.toIntOrNull(),
                        values["SKY"]?.toIntOrNull()
                    ),
                    temperature = TemperatureWrapper(
                        temperature = (values["T1H"] ?: values["TMP"])?.toDoubleOrNull()?.celsius
                    ),
                    precipitation = Precipitation(
                        total = parsePrecipitation(values["RN1"] ?: values["PCP"])?.millimeters
                    ),
                    precipitationProbability = PrecipitationProbability(
                        total = values["POP"]?.toDoubleOrNull()?.percent
                    ),
                    wind = Wind(
                        degree = values["VEC"]?.toDoubleOrNull()?.takeIf { it >= 0.0 },
                        speed = values["WSD"]?.toDoubleOrNull()?.takeIf { it >= 0.0 }?.metersPerSecond
                    ),
                    relativeHumidity = values["REH"]?.toDoubleOrNull()?.percent
                )
            }
            .distinctBy { it.date }
            .sortedBy { it.date }
    }

    /* ------------------------------------------------------------------ */
    /* 일별 예보                                                          */
    /* ------------------------------------------------------------------ */

    private fun getDailyForecast(
        location: Location,
        vilageFcst: List<KmaForecastItem>,
        hourlyForecast: List<HourlyWrapper>?,
        failedFeatures: MutableMap<SourceFeature, Throwable>,
    ): List<DailyWrapper>? {
        if (hourlyForecast.isNullOrEmpty()) {
            failedFeatures[SourceFeature.FORECAST] = InvalidOrIncompleteDataException()
            return null
        }

        val timeZone = location.timeZone
        val dailyMinMax = mutableMapOf<String, Pair<Double?, Double?>>()
        vilageFcst.forEach { item ->
            if (item.fcstDate.isEmpty()) return@forEach
            val current = dailyMinMax[item.fcstDate] ?: Pair(null, null)
            dailyMinMax[item.fcstDate] = when (item.category) {
                "TMN" -> Pair(item.fcstValue.toDoubleOrNull(), current.second)
                "TMX" -> Pair(current.first, item.fcstValue.toDoubleOrNull())
                else -> current
            }
        }

        val days = hourlyForecast
            .groupBy { dateKey(it.date, timeZone) }
            .toSortedMap()

        return days.mapNotNull { (dayKey, hoursOfDay) ->
            val midnight = dateFrom(dayKey, "0000", timeZone) ?: return@mapNotNull null
            val nextDayHours = days[dayKey.nextDayKey()].orEmpty()

            val dayHours = hoursOfDay.filter { localHour(it.date, timeZone) in 6..17 }
            val nightHours = hoursOfDay.filter { localHour(it.date, timeZone) >= 18 } +
                nextDayHours.filter { localHour(it.date, timeZone) <= 5 }

            val minMax = dailyMinMax[dayKey]
            val dayTemperature =
                minMax?.second ?: dayHours.mapNotNull { it.temperature?.temperature?.inCelsius }.maxOrNull()
            val nightTemperature = minMax?.first
                ?: nightHours.mapNotNull { it.temperature?.temperature?.inCelsius }.minOrNull()

            DailyWrapper(
                date = midnight,
                day = buildHalfDay(dayHours, dayTemperature),
                night = buildHalfDay(nightHours, nightTemperature)
            )
        }
    }

    private fun buildHalfDay(
        hours: List<HourlyWrapper>,
        temperature: Double?,
    ): HalfDayWrapper? {
        if (hours.isEmpty() && temperature == null) return null

        val precipitationTotal = hours
            .mapNotNull { it.precipitation?.total?.inMillimeters }
            .takeIf { it.isNotEmpty() }
            ?.sum()
        val precipitationProbability = hours
            .mapNotNull { it.precipitationProbability?.total?.inPercent }
            .maxOrNull()
        val windSpeed = hours.mapNotNull { it.wind?.speed?.inMetersPerSecond }.maxOrNull()
        val windDegrees = hours.mapNotNull { it.wind?.degree }
        val windDegree = circularMeanDegrees(windDegrees)

        return HalfDayWrapper(
            weatherCode = dominantWeatherCode(hours.mapNotNull { it.weatherCode }),
            temperature = TemperatureWrapper(
                temperature = temperature?.celsius
            ),
            precipitation = Precipitation(
                total = precipitationTotal?.millimeters
            ),
            precipitationProbability = PrecipitationProbability(
                total = precipitationProbability?.percent
            ),
            wind = Wind(
                degree = windDegree,
                speed = windSpeed?.metersPerSecond
            )
        )
    }

    private fun dominantWeatherCode(codes: List<WeatherCode>): WeatherCode? {
        return codes.maxByOrNull { weatherCodePriority(it) }
    }

    private fun weatherCodePriority(code: WeatherCode): Int {
        return when (code) {
            WeatherCode.THUNDERSTORM -> 100
            WeatherCode.THUNDER -> 95
            WeatherCode.HAIL -> 90
            WeatherCode.SNOW -> 80
            WeatherCode.SLEET -> 70
            WeatherCode.RAIN -> 60
            WeatherCode.FOG -> 50
            WeatherCode.HAZE -> 45
            WeatherCode.WIND -> 40
            WeatherCode.CLOUDY -> 30
            WeatherCode.PARTLY_CLOUDY -> 20
            WeatherCode.CLEAR -> 10
        }
    }

    /* ------------------------------------------------------------------ */
    /* 대기질                                                             */
    /* ------------------------------------------------------------------ */

    private data class AirResult(
        val wrapper: AirQualityWrapper? = null,
    )

    private fun fetchAirQuality(
        location: Location,
        failedFeatures: MutableMap<SourceFeature, Throwable>,
    ): Observable<AirResult> {
        val apiKey = resolvedAirQualityApiKey()
        if (apiKey.isEmpty()) {
            failedFeatures[SourceFeature.AIR_QUALITY] = ApiKeyMissingException()
            return Observable.just(AirResult())
        }

        val parameters = location.parameters[id].orEmpty()
        val sido = parameters["sido"]?.takeIf { it.isNotEmpty() }
            ?: AirKoreaSido.resolve(location.latitude, location.longitude)
        val station = parameters["airStation"].orEmpty()

        val byStation = if (station.isNotEmpty()) {
            mKmaApi.getStationAirQuality(
                serviceKey = apiKey,
                returnType = "json",
                numOfRows = 6,
                pageNo = 1,
                stationName = station,
                dataTerm = "DAILY",
                ver = "1.3"
            ).map { it.requireItems() }
        } else {
            Observable.just(emptyList())
        }

        return byStation
            .flatMap { items ->
                if (items.isNotEmpty()) {
                    Observable.just(items)
                } else {
                    mKmaApi.getCityAirQuality(
                        serviceKey = apiKey,
                        returnType = "json",
                        numOfRows = 100,
                        pageNo = 1,
                        sidoName = sido,
                        ver = "1.3"
                    ).map { response ->
                        val cityItems = response.requireItems()
                        val matched = cityItems.filter { it.stationName == station }
                        matched.ifEmpty { cityItems }
                    }
                }
            }
            .map { items -> AirResult(getAirQuality(items)) }
            .onErrorResumeNext { error ->
                failedFeatures[SourceFeature.AIR_QUALITY] = error.toSourceException()
                Observable.just(AirResult())
            }
    }

    private fun getAirQuality(items: List<AirQualityItem>): AirQualityWrapper? {
        val airQuality = kmaAirQuality(items) ?: return null
        return AirQualityWrapper(current = airQuality)
    }

    /* ------------------------------------------------------------------ */
    /* 위치별 파라미터 (가장 가까운 측정소)                                */
    /* ------------------------------------------------------------------ */

    override fun needsLocationParametersRefresh(
        location: Location,
        coordinatesChanged: Boolean,
        features: List<SourceFeature>,
    ): Boolean {
        if (coordinatesChanged) return true
        return SourceFeature.AIR_QUALITY in features &&
            location.parameters[id]?.get("airStation") == null
    }

    override fun requestLocationParameters(
        context: Context,
        location: Location,
    ): Observable<Map<String, String>> {
        val sido = AirKoreaSido.resolve(location.latitude, location.longitude)
        val apiKey = resolvedAirQualityApiKey()
        if (apiKey.isEmpty()) {
            return Observable.just(mapOf("sido" to sido, "airStation" to ""))
        }

        // 1순위: 측정소 목록(위경도 포함)에서 가장 가까운 측정소
        // 2순위: 시·도 실시간 목록의 측정소 이름으로 추정 (측정소정보 서비스를 신청하지 않은 경우)
        val station = mKmaApi.getStationList(
            serviceKey = apiKey,
            returnType = "json",
            numOfRows = 200,
            pageNo = 1,
            addr = sido
        ).map { response ->
            pickNearestStation(location, response.requireItems())
        }.onErrorResumeNext {
            mKmaApi.getCityAirQuality(
                serviceKey = apiKey,
                returnType = "json",
                numOfRows = 100,
                pageNo = 1,
                sidoName = sido,
                ver = "1.3"
            ).map { response ->
                pickStationByName(location, response.requireItems())
            }
        }.onErrorReturn { "" }

        return station.map { mapOf("sido" to sido, "airStation" to it) }
    }

    private fun pickNearestStation(
        location: Location,
        stations: List<AirStationItem>,
    ): String {
        return stations
            .mapNotNull { station ->
                val latitude = station.dmX.toDoubleOrNull()
                val longitude = station.dmY.toDoubleOrNull()
                if (latitude == null || longitude == null || station.stationName.isEmpty()) {
                    null
                } else {
                    AirKoreaSido.distanceKm(
                        location.latitude,
                        location.longitude,
                        latitude,
                        longitude
                    ) to station.stationName
                }
            }
            .minByOrNull { it.first }
            ?.second
            ?: ""
    }

    private fun pickStationByName(
        location: Location,
        items: List<AirQualityItem>,
    ): String {
        if (items.isEmpty()) return ""
        val candidates = listOfNotNull(
            location.admin3,
            location.admin2,
            location.district,
            location.admin4,
            location.city
        ).map { it.trim() }.filter { it.isNotEmpty() }

        items.firstOrNull { item ->
            item.stationName.isNotEmpty() && candidates.any { candidate ->
                candidate == item.stationName ||
                    candidate.endsWith(item.stationName) ||
                    item.stationName.endsWith(candidate)
            }
        }?.let { return it.stationName }

        return items.first().stationName
    }

    /* ------------------------------------------------------------------ */
    /* 값 변환 도우미                                                     */
    /* ------------------------------------------------------------------ */

    /** 초단기실황(obsrValue)과 예보(fcstValue)를 같은 방식으로 읽는다. */
    private val KmaForecastItem.value: String
        get() = fcstValue.ifEmpty { obsrValue }

    private fun parsePrecipitation(value: String?): Double? {
        if (value.isNullOrBlank()) return null
        val text = value.trim()
        if (text == "강수없음" || text == "적설없음" || text == "0") return 0.0
        return NUMBER_REGEX.find(text)?.value?.toDoubleOrNull() ?: 0.05
    }

    private fun weatherCodeFromPty(pty: Int?, sky: Int?): WeatherCode? = kmaWeatherCode(pty, sky)

    private fun dateFrom(date: String, time: String, timeZone: TimeZone): Date? = kmaDate(date, time, timeZone)

    private fun dateKey(date: Date, timeZone: TimeZone): String {
        val calendar = Calendar.getInstance(timeZone)
        calendar.time = date
        return String.format(
            Locale.ROOT,
            "%04d%02d%02d",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    private fun localHour(date: Date, timeZone: TimeZone): Int {
        val calendar = Calendar.getInstance(timeZone)
        calendar.time = date
        return calendar.get(Calendar.HOUR_OF_DAY)
    }

    private fun String.nextDayKey(): String {
        val calendar = Calendar.getInstance()
        calendar.clear()
        calendar.set(
            substring(0, 4).toIntOrNull() ?: return this,
            (substring(4, 6).toIntOrNull() ?: 1) - 1,
            substring(6, 8).toIntOrNull() ?: 1,
            0,
            0,
            0
        )
        calendar.add(Calendar.DAY_OF_MONTH, 1)
        return String.format(
            Locale.ROOT,
            "%04d%02d%02d",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    private fun Throwable.toSourceException(): Throwable {
        return when (this) {
            is HttpException -> when (code()) {
                401, 403 -> ApiUnauthorizedException()
                else -> this
            }

            else -> this
        }
    }

    /* ------------------------------------------------------------------ */
    /* 위치 검색                                                          */
    /* ------------------------------------------------------------------ */

    override val knownAmbiguousCountryCodes: Array<String> = emptyArray()

    override val locationSearchAttribution by lazy {
        if (isKoreanLocale) {
            "대한민국 행정구역(행정안전부 기준) • 지도 데이터 © OpenStreetMap contributors"
        } else {
            "Korean administrative divisions • Map data © OpenStreetMap contributors"
        }
    }

    /**
     * 내장 목록에 없는 이름(동·지명 등)은 Open-Meteo 지오코딩에 기대는 폴백.
     * 기상청 API 키와 무관하게 동작하므로 지도 검색용으로만 쓴다.
     */
    private val mFallbackGeocodingApi: OpenMeteoGeocodingApi by lazy {
        client.baseUrl(FALLBACK_GEOCODING_BASE_URL).build().create(OpenMeteoGeocodingApi::class.java)
    }

    /** 내장 목록에 없는 동·도로명을 찾는다. */
    private val mNominatimSearch by lazy { KmaNominatimSearch() }

    override fun requestLocationSearch(
        context: Context,
        query: String,
    ): Observable<List<LocationAddressInfo>> {
        val local = KmaLocations.search(query).map { kmaAddressInfo(it) }

        // 내장 행정구역과 Nominatim(동·도로명) 결과를 함께 보여 준다
        return Observable.fromCallable { mNominatimSearch.searchWithStatus(query) }
            .flatMap { remote ->
                val merged = mergeKmaSearchResults(local, (remote as? NominatimResult.Success)?.items.orEmpty())
                if (merged.isNotEmpty()) {
                    Observable.just(merged)
                } else {
                    requestFallbackSearch(context, query).flatMap { results ->
                        val error = nominatimSearchError(remote)
                        if (results.isEmpty() && error != null) {
                            Observable.error(error)
                        } else {
                            Observable.just(results)
                        }
                    }
                }
            }
    }

    /** 내장 목록과 Nominatim이 모두 비었을 때만 쓴다. 오류는 빈 목록이 된다. */
    private fun requestFallbackSearch(
        context: Context,
        query: String,
    ): Observable<List<LocationAddressInfo>> {
        return mFallbackGeocodingApi.getLocations(
            name = query.trim(),
            count = 20,
            language = context.currentLocale.code
        ).map { results ->
            results.results.orEmpty()
                .filter { it.countryCode.equals("KR", ignoreCase = true) }
                .map { result ->
                    LocationAddressInfo(
                        latitude = result.latitude,
                        longitude = result.longitude,
                        timeZoneId = result.timezone ?: "Asia/Seoul",
                        country = result.country ?: "대한민국",
                        countryCode = "KR",
                        admin1 = result.admin1,
                        admin2 = result.admin2,
                        city = result.name
                    )
                }
        }.onErrorReturnItem(emptyList())
    }

    /* ------------------------------------------------------------------ */
    /* 설정                                                               */
    /* ------------------------------------------------------------------ */

    private val config = SourceConfigStore(context, id)

    private var kmaApiKey: String
        set(value) {
            // 붙여넣기로 섞여 들어간 공백·줄바꿈은 저장하기 전에 지운다
            config.edit().putString("kmaApiKey", normalizeKmaApiKey(value)).apply()
            // 예전 버전에서 따로 넣어 둔 에어코리아 키가 공용 키를 가리지 않도록 지운다
            if (config.getString("airQualityApiKey", null) != null) {
                config.edit().remove("airQualityApiKey").apply()
            }
        }
        // 예전 버전이 공백이 섞인 키를 저장해 두었어도 읽는 시점에 다시 정리한다
        get() = normalizeKmaApiKey(config.getString("kmaApiKey", null) ?: "")

    /** 도로 CCTV 카드에서만 쓰는 선택 입력 키. */
    private var itsApiKey: String
        set(value) {
            config.edit().putString(ITS_API_KEY, normalizeItsApiKey(value)).apply()
        }
        get() = normalizeItsApiKey(config.getString(ITS_API_KEY, null) ?: "")

    /**
     * 공공데이터포털 인증키는 「Encoding」과 「Decoding」 두 가지 형태로 보여 준다.
     * Retrofit이 쿼리를 다시 인코딩하므로, 인코딩된 키를 그대로 쓰면 %가 %25로 이중 인코딩되어
     * 인증에 실패한다. 따라서 %가 들어 있으면 한 번 디코딩한 원본 키로 되돌려 쓴다.
     */
    private fun resolvedWeatherApiKey(): String = normalizeKmaApiKey(kmaApiKey)

    /**
     * 공공데이터포털 인증키는 계정당 하나이므로, 기상청과 에어코리아가 같은 키를 쓴다.
     */
    private fun resolvedAirQualityApiKey(): String = resolvedWeatherApiKey()

    override val isConfigured: Boolean
        get() = resolvedWeatherApiKey().isNotEmpty()

    override val isRestricted: Boolean
        get() = resolvedWeatherApiKey().isEmpty()

    override fun getPreferences(context: Context): List<Preference> {
        return listOf(
            EditTextPreference(
                titleId = R.string.settings_weather_source_kma_api_key,
                summary = { c, content ->
                    if (content.isEmpty()) {
                        c.getString(R.string.settings_weather_source_kma_api_key_empty)
                    } else {
                        c.getString(
                            R.string.settings_weather_source_kma_api_key_set,
                            content.takeLast(4)
                        )
                    }
                },
                content = kmaApiKey,
                placeholder = "data.go.kr 일반 인증키 (Encoding/Decoding 모두 가능)",
                onValueChanged = {
                    kmaApiKey = it
                }
            ),
            EditTextPreference(
                titleId = R.string.settings_weather_source_its_api_key,
                summary = { c, content ->
                    if (content.isEmpty()) {
                        c.getString(R.string.settings_weather_source_its_api_key_empty)
                    } else {
                        c.getString(R.string.settings_weather_source_kma_api_key_set, content.takeLast(4))
                    }
                },
                content = itsApiKey,
                placeholder = context.getString(R.string.settings_weather_source_its_api_key_empty),
                onValueChanged = {
                    itsApiKey = it
                }
            )
        )
    }

    companion object {
        const val SOURCE_ID = "kma"
        const val ITS_API_KEY = "itsApiKey"

        private const val BASE_URL = "https://apis.data.go.kr/"

        /** 내장 목록에 없는 검색어를 넘길 Open-Meteo 지오코딩 주소. */
        private const val FALLBACK_GEOCODING_BASE_URL = "https://geocoding-api.open-meteo.com/"
        private val NUMBER_REGEX = Regex("-?\\d+(\\.\\d+)?")
    }
}

/* ------------------------------------------------------------------ */
/* 위치 검색 결과 변환 (Context 없이 동작해 단위 테스트로 검증한다)    */
/* ------------------------------------------------------------------ */

/** 앞의 목록을 우선해 (시·도, 시·군·구, 상세 지역)이 같은 결과를 하나로 합친다. */
internal fun mergeKmaSearchResults(
    local: List<LocationAddressInfo>,
    remote: List<LocationAddressInfo>,
): List<LocationAddressInfo> = (local + remote).distinctBy { Triple(it.admin1, it.city, it.district) }

/** 결과가 하나도 없을 때, Nominatim 실패를 화면의 오류 안내로 바꾼다. */
private fun nominatimSearchError(result: NominatimResult): Exception? = when (result) {
    is NominatimResult.Success -> null
    NominatimResult.Blocked -> ApiUnauthorizedException()
    NominatimResult.RateLimited -> ApiLimitReachedException()
    NominatimResult.Failed -> LocationSearchException()
}

/**
 * 내장 행정구역을 앱의 위치 정보로 바꾼다.
 *
 * 기상청·에어코리아는 대한민국 안에서만 동작하므로 나라와 시간대를 고정하고,
 * 주소는 `시·도 / 시·군 / 구` 순서로 채운다(예: `강원특별자치도 / 태백시`).
 */
internal fun kmaAddressInfo(place: KmaPlace): LocationAddressInfo {
    val isProvince = place.level == KmaPlaceLevel.PROVINCE
    val isSubDistrict = place.level == KmaPlaceLevel.SUB_DISTRICT
    return LocationAddressInfo(
        latitude = place.latitude,
        longitude = place.longitude,
        timeZoneId = "Asia/Seoul",
        country = "대한민국",
        countryCode = "KR",
        admin1 = if (isProvince) place.name else place.province,
        city = when {
            isProvince -> null
            isSubDistrict -> place.city
            else -> place.name
        },
        district = if (isSubDistrict) place.name else null
    )
}

/* ------------------------------------------------------------------ */
/* 대기질 환산 (Context 없이 동작해 단위 테스트로 검증한다)            */
/* ------------------------------------------------------------------ */

/**
 * 에어코리아 측정값을 앱의 대기질 모델로 바꾼다.
 *
 * 에어코리아는 SO₂·NO₂·O₃·CO를 ppm으로 주므로 ppb로 바꿔(×1000) µg/m³로 환산해 저장한다.
 * (CO는 화면에서 mg/m³로 표시되지만, 저장은 다른 소스와 같이 µg/m³로 맞춘다)
 */
internal fun kmaAirQuality(items: List<AirQualityItem>): AirQuality? {
    val latest = items.maxByOrNull { it.dataTime } ?: return null
    val airQuality = AirQuality(
        pM25 = latest.pm25Value.toDoubleOrNull()?.microgramsPerCubicMeter,
        pM10 = latest.pm10Value.toDoubleOrNull()?.microgramsPerCubicMeter,
        sO2 = computePollutantInUgm3FromPpb(
            molecularMass = 64.066,
            concentrationInPpb = latest.so2Value.toDoubleOrNull()?.times(1000)
        )?.microgramsPerCubicMeter,
        nO2 = computePollutantInUgm3FromPpb(
            molecularMass = 46.0055,
            concentrationInPpb = latest.no2Value.toDoubleOrNull()?.times(1000)
        )?.microgramsPerCubicMeter,
        o3 = computePollutantInUgm3FromPpb(
            molecularMass = 48.0,
            concentrationInPpb = latest.o3Value.toDoubleOrNull()?.times(1000)
        )?.microgramsPerCubicMeter,
        cO = computePollutantInUgm3FromPpb(
            molecularMass = 28.01,
            concentrationInPpb = latest.coValue.toDoubleOrNull()?.times(1000)
        )?.microgramsPerCubicMeter
    )
    return if (airQuality.isValid) airQuality else null
}

/* ------------------------------------------------------------------ */
/* 인증키·날씨 코드 도우미 (Context 없이 동작해 단위 테스트로 검증한다) */
/* ------------------------------------------------------------------ */

/**
 * 풍향(도)들의 원형 평균(circular mean)을 구한다.
 *
 * 풍향은 0°와 360°가 같은 북풍인 각도라서 산술 평균을 내면 350°와 10°의 평균이 180°(남풍)으로
 * 반대로 나온다. 각도를 단위 벡터 (cos, sin)로 바꿔 더한 뒤 atan2로 다시 각도로 되돌린다.
 * 정반대 풍향(예: 0°와 180°)처럼 벡터 합이 0에 가까우면 평균 방향을 정할 수 없으므로 null을 돌려준다.
 * 결과는 [0.0, 360.0) 범위다.
 */
internal fun circularMeanDegrees(degrees: List<Double>): Double? {
    if (degrees.isEmpty()) return null
    var sumSin = 0.0
    var sumCos = 0.0
    degrees.forEach { degree ->
        val radians = Math.toRadians(degree)
        sumSin += kotlin.math.sin(radians)
        sumCos += kotlin.math.cos(radians)
    }
    if (kotlin.math.hypot(sumSin, sumCos) < 1e-6) return null
    val mean = Math.toDegrees(kotlin.math.atan2(sumSin, sumCos))
    return ((mean % 360.0) + 360.0) % 360.0
}

private val KMA_API_KEY_WHITESPACE = Regex("\\s+")

/**
 * 공공데이터포털 인증키에서 붙여넣기로 섞여 들어간 공백·줄바꿈·탭을 모두 제거한다.
 *
 * 기상청·에어코리아가 같이 쓰는 공용 인증키는 길어서 복사·붙여넣기 과정에 줄바꿈이 끼기 쉽고,
 * 그대로 저장하면 인증에 실패한다(SERVICE_KEY_IS_NOT_REGISTERED_ERROR).
 *
 * 공공데이터포털은 「Encoding」과 「Decoding」 두 형태로 키를 보여 준다. Retrofit이 쿼리를 다시
 * 인코딩하므로 인코딩된 키를 그대로 쓰면 %가 %25로 이중 인코딩되어 인증에 실패한다. 그래서 %가 들어
 * 있으면 한 번 디코딩해 원본 키로 되돌리고, URLDecoder가 '+'를 공백으로 바꾸는 것은 다시 '+'로 되돌린다.
 */
internal fun normalizeKmaApiKey(raw: String): String {
    val compact = raw.replace(KMA_API_KEY_WHITESPACE, "")
    if (compact.isEmpty() || !compact.contains('%')) return compact
    return try {
        URLDecoder.decode(compact, "UTF-8").replace(' ', '+')
    } catch (e: IllegalArgumentException) {
        // % 뒤가 올바른 16진수가 아니면 인코딩되지 않은 키로 보고 그대로 쓴다
        compact
    }
}

/** PTY(강수형태)와 SKY(하늘상태)를 앱의 날씨 코드로 바꾼다. */
internal fun kmaWeatherCode(pty: Int?, sky: Int?): WeatherCode? {
    when (pty) {
        1, 4, 5 -> return WeatherCode.RAIN
        2, 6 -> return WeatherCode.SLEET
        3, 7 -> return WeatherCode.SNOW
    }
    return when (sky) {
        1 -> WeatherCode.CLEAR
        3 -> WeatherCode.PARTLY_CLOUDY
        4 -> WeatherCode.CLOUDY
        else -> null
    }
}

/** 기상청 예보의 날짜(yyyyMMdd)·시각(HHmm)을 지정한 시간대의 시각으로 바꾼다. */
internal fun kmaDate(date: String, time: String, timeZone: TimeZone): Date? {
    if (date.length < 8) return null
    val year = date.substring(0, 4).toIntOrNull() ?: return null
    val month = date.substring(4, 6).toIntOrNull() ?: return null
    val day = date.substring(6, 8).toIntOrNull() ?: return null
    val paddedTime = time.padEnd(4, '0')
    val hour = paddedTime.substring(0, 2).toIntOrNull() ?: 0
    val minute = paddedTime.substring(2, 4).toIntOrNull() ?: 0

    val calendar = Calendar.getInstance(timeZone)
    calendar.clear()
    calendar.set(year, month - 1, day, hour, minute, 0)
    return calendar.time
}

/**
 * 초단기예보(getUltraSrtFcst) 항목에서 지금과 가장 가까운 시각의 PTY·SKY로 날씨 코드를 만든다.
 * 비가 오지 않는 날(PTY=0)에도 SKY(맑음·구름)를 읽을 수 있어 현재 날씨 아이콘이 비지 않는다.
 */
internal fun nearestUltraSrtWeatherCode(
    items: List<KmaForecastItem>,
    timeZone: TimeZone,
    nowMillis: Long,
): WeatherCode? {
    val skyItems = items.filter { it.category == "PTY" || it.category == "SKY" }
    val nearestTime = skyItems
        .mapNotNull { kmaDate(it.fcstDate, it.fcstTime, timeZone)?.time }
        .minByOrNull { kotlin.math.abs(it - nowMillis) }
        ?: return null
    val values = skyItems
        .filter { kmaDate(it.fcstDate, it.fcstTime, timeZone)?.time == nearestTime }
        .associate { it.category to it.fcstValue }
    return kmaWeatherCode(values["PTY"]?.toIntOrNull(), values["SKY"]?.toIntOrNull())
}

/**
 * 현재 날씨 코드를 정한다.
 * 1) 초단기실황의 PTY가 비·눈이면 그 값을 쓴다(실측).
 * 2) 비가 오지 않으면 시간별 예보 중 지금과 가장 가까운 시각의 코드를 쓴다.
 * 3) 시간별 예보를 요청하지 않았거나(wantsForecast=false) 비어 있으면 초단기예보의 SKY·PTY로 채운다.
 */
internal fun resolveCurrentWeatherCode(
    ncstPty: Int?,
    hourlyWeatherCode: WeatherCode?,
    ultraSrtFcstItems: List<KmaForecastItem>,
    timeZone: TimeZone,
    nowMillis: Long,
): WeatherCode? {
    if (ncstPty != null && ncstPty != 0) {
        return kmaWeatherCode(ncstPty, null)
    }
    return hourlyWeatherCode ?: nearestUltraSrtWeatherCode(ultraSrtFcstItems, timeZone, nowMillis)
}
