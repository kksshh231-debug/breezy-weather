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
import breezyweather.domain.source.SourceContinent
import breezyweather.domain.source.SourceFeature
import breezyweather.domain.weather.model.AirQuality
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
import org.breezyweather.common.exceptions.ApiUnauthorizedException
import org.breezyweather.common.exceptions.InvalidOrIncompleteDataException
import org.breezyweather.common.extensions.code
import org.breezyweather.common.extensions.currentLocale
import org.breezyweather.common.extensions.getCountryName
import org.breezyweather.common.preference.EditTextPreference
import org.breezyweather.common.preference.Preference
import org.breezyweather.common.source.ConfigurableSource
import org.breezyweather.common.source.HttpSource
import org.breezyweather.common.source.LocationParametersSource
import org.breezyweather.common.source.WeatherSource
import org.breezyweather.common.source.WeatherSource.Companion.PRIORITY_HIGHEST
import org.breezyweather.common.source.WeatherSource.Companion.PRIORITY_NONE
import org.breezyweather.domain.settings.SourceConfigStore
import org.breezyweather.sources.kma.json.AirQualityItem
import org.breezyweather.sources.kma.json.AirStationItem
import org.breezyweather.sources.kma.json.KmaForecastItem
import org.breezyweather.sources.kma.json.KmaForecastResponse
import org.breezyweather.sources.kma.json.requireItems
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
) : HttpSource(), WeatherSource, ConfigurableSource, LocationParametersSource {

    override val id = "kma"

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

    override val supportedFeatures = mapOf(
        SourceFeature.FORECAST to weatherAttribution,
        SourceFeature.CURRENT to weatherAttribution,
        SourceFeature.AIR_QUALITY to airQualityAttribution
    )

    override val attributionLinks = mapOf(
        "기상청" to "https://www.kma.go.kr/",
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

        return Observable.zip(ncst, ultraSrtFcst, vilageFcst, airQuality) { ncstItems, ultraItems, vilageItems, air ->
            val hourlyForecast = if (wantsForecast) {
                getHourlyForecast(location, vilageItems, ultraItems)
            } else {
                null
            }

            WeatherWrapper(
                current = if (wantsCurrent) {
                    getCurrent(location, now, ncstItems, hourlyForecast, failedFeatures)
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
                failedFeatures = failedFeatures
            )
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
        failedFeatures: MutableMap<SourceFeature, Throwable>,
    ): CurrentWrapper? {
        val nearestHourly = hourlyForecast?.minByOrNull {
            kotlin.math.abs(it.date.time - now.timeInMillis)
        }

        if (ncstItems.isEmpty()) {
            // 실황이 없으면 가장 가까운 시간별 예보 값으로 대신한다
            return nearestHourly?.let {
                CurrentWrapper(
                    weatherCode = it.weatherCode,
                    temperature = it.temperature,
                    wind = it.wind,
                    relativeHumidity = it.relativeHumidity,
                    cloudCover = it.cloudCover
                )
            } ?: run {
                failedFeatures[SourceFeature.CURRENT] = InvalidOrIncompleteDataException()
                null
            }
        }

        val values = ncstItems.associate { it.category to it.value }
        val pty = values["PTY"]?.toIntOrNull()
        val sky = nearestHourly?.weatherCode
        val weatherCode = when {
            pty != null && pty != 0 -> weatherCodeFromPty(pty, null)
            else -> sky
        }

        return CurrentWrapper(
            weatherCode = weatherCode,
            temperature = TemperatureWrapper(
                temperature = values["T1H"]?.toDoubleOrNull()?.celsius
            ),
            wind = Wind(
                degree = values["VEC"]?.toDoubleOrNull(),
                speed = values["WSD"]?.toDoubleOrNull()?.metersPerSecond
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
                        degree = values["VEC"]?.toDoubleOrNull(),
                        speed = values["WSD"]?.toDoubleOrNull()?.metersPerSecond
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
        val windDegree = if (windDegrees.isEmpty()) null else windDegrees.average()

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
        val latest = items.maxByOrNull { it.dataTime } ?: return null
        val airQuality = AirQuality(
            pM25 = latest.pm25Value.toDoubleOrNull()?.microgramsPerCubicMeter,
            pM10 = latest.pm10Value.toDoubleOrNull()?.microgramsPerCubicMeter,
            // 에어코리아는 SO2·NO2·O3·CO를 ppm으로 준다 → ppb로 바꿔 µg/m³(CO는 mg/m³)로 환산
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
                concentrationInPpb = latest.coValue.toDoubleOrNull()
            )?.milligramsPerCubicMeter
        )
        if (!airQuality.isValid) return null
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

    private fun weatherCodeFromPty(pty: Int?, sky: Int?): WeatherCode? {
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

    private fun dateFrom(date: String, time: String, timeZone: TimeZone): Date? {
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
    /* 설정                                                               */
    /* ------------------------------------------------------------------ */

    private val config = SourceConfigStore(context, id)

    private var kmaApiKey: String
        set(value) {
            config.edit().putString("kmaApiKey", value).apply()
        }
        get() = config.getString("kmaApiKey", null) ?: ""

    private var airQualityApiKey: String
        set(value) {
            config.edit().putString("airQualityApiKey", value).apply()
        }
        get() = config.getString("airQualityApiKey", null) ?: ""

    /**
     * 공공데이터포털 인증키는 「Encoding」과 「Decoding」 두 가지 형태로 보여 준다.
     * Retrofit이 쿼리를 다시 인코딩하므로, 인코딩된 키를 그대로 쓰면 %가 %25로 이중 인코딩되어
     * 인증에 실패한다. 따라서 %가 들어 있으면 한 번 디코딩한 원본 키로 되돌려 쓴다.
     */
    private fun normalizeApiKey(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || !trimmed.contains('%')) return trimmed
        return try {
            val decoded = URLDecoder.decode(trimmed, "UTF-8")
            if (decoded.contains(' ')) trimmed else decoded
        } catch (e: IllegalArgumentException) {
            trimmed
        }
    }

    private fun resolvedWeatherApiKey(): String = normalizeApiKey(kmaApiKey)

    private fun resolvedAirQualityApiKey(): String {
        val airKey = normalizeApiKey(airQualityApiKey)
        return airKey.ifEmpty { resolvedWeatherApiKey() }
    }

    override val isConfigured: Boolean
        get() = resolvedWeatherApiKey().isNotEmpty()

    override val isRestricted: Boolean
        get() = resolvedWeatherApiKey().isEmpty()

    override fun getPreferences(context: Context): List<Preference> {
        return listOf(
            EditTextPreference(
                titleId = R.string.settings_weather_source_kma_api_key,
                summary = { c, content ->
                    content.ifEmpty { c.getString(R.string.settings_source_default_value) }
                },
                content = kmaApiKey,
                placeholder = "공공데이터포털 인증키",
                onValueChanged = {
                    kmaApiKey = it
                }
            ),
            EditTextPreference(
                titleId = R.string.settings_weather_source_kma_air_quality_api_key,
                summary = { c, content ->
                    content.ifEmpty { c.getString(R.string.settings_weather_source_kma_air_quality_api_key_summary) }
                },
                content = airQualityApiKey,
                placeholder = "비우면 위 인증키 사용",
                onValueChanged = {
                    airQualityApiKey = it
                }
            )
        )
    }

    companion object {
        private const val BASE_URL = "https://apis.data.go.kr/"
        private val NUMBER_REGEX = Regex("-?\\d+(\\.\\d+)?")
    }
}
