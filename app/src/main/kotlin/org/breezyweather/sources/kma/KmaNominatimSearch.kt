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

import breezyweather.domain.location.model.LocationAddressInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * OpenStreetMap Nominatim으로 대한민국의 동·도로명을 찾는다.
 *
 * 사용 정책상 앱을 알리는 User-Agent가 필요하고, 입력 중 자동 검색에는 쓸 수 없다(검색 버튼을 눌렀을 때만 호출된다).
 * 앱 공용 클라이언트는 디버그 빌드에서 주소 전체를 로그에 남기므로, 검색어가 남지 않게 전용 클라이언트를 쓴다.
 */
internal sealed interface NominatimResult {
    data class Success(val items: List<LocationAddressInfo>) : NominatimResult

    /** HTTP 403: 사용 정책에 걸려 거절됨 */
    data object Blocked : NominatimResult

    /** HTTP 429: 요청이 너무 잦음 */
    data object RateLimited : NominatimResult

    /** 네트워크 오류나 그 밖의 HTTP 오류 */
    data object Failed : NominatimResult
}

internal class KmaNominatimSearch(
    private val client: OkHttpClient = defaultClient,
) {

    /** 실패 원인이 필요 없을 때 쓴다. 모든 오류는 빈 목록이 된다. */
    fun search(query: String): List<LocationAddressInfo> =
        (searchWithStatus(query) as? NominatimResult.Success)?.items.orEmpty()

    /** 빈 검색어와 한 글자 검색어는 요청하지 않는다. 검색어는 로그에 남기지 않는다. */
    fun searchWithStatus(query: String): NominatimResult {
        val keyword = query.trim()
        if (keyword.length < MIN_QUERY_LENGTH) return NominatimResult.Success(emptyList())

        val url = BASE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("format", "jsonv2")
            .addQueryParameter("countrycodes", "kr")
            .addQueryParameter("accept-language", "ko")
            .addQueryParameter("addressdetails", "1")
            .addQueryParameter("limit", "10")
            .addQueryParameter("q", keyword)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "BreezyKMA/6.2.3 (Android)")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful ->
                        NominatimResult.Success(parseKmaNominatimResponse(response.body.string()))
                    response.code == 403 -> NominatimResult.Blocked
                    response.code == 429 -> NominatimResult.RateLimited
                    else -> NominatimResult.Failed
                }
            }
        } catch (e: IOException) {
            NominatimResult.Failed
        }
    }

    companion object {
        private const val MIN_QUERY_LENGTH = 2
        private const val BASE_URL = "https://nominatim.openstreetmap.org/search"

        private val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .callTimeout(10, TimeUnit.SECONDS)
                .build()
        }
    }
}

/** 특별시·광역시는 `province` 없이 `city`에 시·도 이름이 온다. */
private val METROPOLITAN_SUFFIXES = listOf("특별시", "광역시", "특별자치시")

/**
 * Nominatim `jsonv2` 응답을 `시·도 / 시·군·구 / 구·읍면동·도로명`으로 정리한다.
 * 같은 도로가 여러 구간으로 오면 하나만 남긴다.
 */
internal fun parseKmaNominatimResponse(body: String): List<LocationAddressInfo> {
    val results = try {
        Json.parseToJsonElement(body) as? JsonArray
    } catch (e: IllegalArgumentException) {
        // SerializationException 포함
        null
    } ?: return emptyList()

    return results.filterIsInstance<JsonObject>()
        .mapNotNull { toAddressInfo(it) }
        .distinctBy { Triple(it.admin1, it.city, it.district) }
}

/** 통합특별시 안에서는 `city`에 광역시 이름이나 약칭 `광주`가 올 수 있다. */
private fun isMergedGwangju(province: String?, city: String?): Boolean =
    province?.contains("전남광주통합특별시") == true && (city == "광주" || city == "광주광역시")

private fun toAddressInfo(result: JsonObject): LocationAddressInfo? {
    val latitude = result.string("lat")?.toDoubleOrNull() ?: return null
    val longitude = result.string("lon")?.toDoubleOrNull() ?: return null
    val address = result["address"] as? JsonObject ?: return null
    fun part(vararg keys: String): String? = keys.firstNotNullOfOrNull { address.string(it) }

    val cityName = part("city")
    val hasMetropolitanName = cityName != null && METROPOLITAN_SUFFIXES.any { cityName.endsWith(it) }
    val province = part("province", "state") ?: cityName?.takeIf { hasMetropolitanName }
    val isMetropolitan = hasMetropolitanName || isMergedGwangju(province, cityName)
    val gu = part("borough", "city_district", "district")
    val town = part("town", "village")
    val dong = part("suburb", "quarter", "neighbourhood")
    val road = part("road")
    val name = result.string("name")

    // 시·군이 있으면 그것을, 특별시·광역시에서는 구를 대표 지역으로 쓴다
    val municipality = cityName?.takeUnless { isMetropolitan } ?: part("county")
    val city = municipality ?: gu ?: town ?: dong ?: name ?: province ?: return null
    val district = listOfNotNull(gu, town, dong, road)
        .distinct()
        .filter { it != city }
        .joinToString(" ")
        .ifEmpty { name?.takeIf { it != city && it != province }.orEmpty() }

    return LocationAddressInfo(
        latitude = latitude,
        longitude = longitude,
        timeZoneId = "Asia/Seoul",
        country = "대한민국",
        countryCode = "KR",
        admin1 = province,
        city = city,
        district = district.ifEmpty { null }
    )
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
