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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class RoadCctv(
    val name: String,
    val url: String,
    val latitude: Double,
    val longitude: Double,
    val resolution: String?,
    val distanceKm: Double,
)

sealed class CctvResult {
    data class Success(val items: List<RoadCctv>) : CctvResult()
    data object Empty : CctvResult()

    /** API 키가 거절됨 (HTTP 401/403 또는 응답의 인증 오류) */
    data object Unauthorized : CctvResult()

    /** 연결 실패·시간 초과 */
    data object NetworkError : CctvResult()

    /** 그 밖의 서버 오류나 해석할 수 없는 응답 */
    data object ServerError : CctvResult()
}

/**
 * 국가교통정보센터(ITS) 고속도로·국도 CCTV 조회.
 *
 * 좌표와 API 키가 들어간 주소는 어디에도 로그로 남기지 않는다.
 */
class ItsCctvRepository(
    private val client: OkHttpClient = defaultClient,
    private val baseUrl: String = BASE_URL,
) {

    suspend fun findNearby(latitude: Double, longitude: Double, apiKey: String): CctvResult {
        val key = effectiveItsApiKey(apiKey)
        for (radius in SEARCH_RADII) {
            var result = request(latitude, longitude, radius, key, "all")
            // 연결 자체가 안 되거나 키가 거절된 경우에는 다시 불러도 같으므로 바로 끝낸다
            if (result is CctvResult.NetworkError || result is CctvResult.Unauthorized) return result
            if (result !is CctvResult.Success) {
                result = merge(
                    request(latitude, longitude, radius, key, "ex"),
                    request(latitude, longitude, radius, key, "its")
                )
            }
            if (result !is CctvResult.Empty) return result
        }
        return CctvResult.Empty
    }

    private fun merge(first: CctvResult, second: CctvResult): CctvResult {
        val items = listOf(first, second)
            .filterIsInstance<CctvResult.Success>()
            .flatMap { it.items }
        if (items.isNotEmpty()) return CctvResult.Success(nearest(items))
        return listOf(first, second).firstOrNull { it !is CctvResult.Empty } ?: CctvResult.Empty
    }

    private suspend fun request(
        latitude: Double,
        longitude: Double,
        radius: Double,
        apiKey: String,
        type: String,
    ): CctvResult {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addQueryParameter("apiKey", apiKey)
            .addQueryParameter("type", type)
            .addQueryParameter("cctvType", "1")
            .addQueryParameter("minX", (longitude - radius).toString())
            .addQueryParameter("maxX", (longitude + radius).toString())
            .addQueryParameter("minY", (latitude - radius).toString())
            .addQueryParameter("maxY", (latitude + radius).toString())
            .addQueryParameter("getType", "json")
            .build()
        return try {
            runInterruptible(Dispatchers.IO) {
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    when {
                        response.code == 401 || response.code == 403 -> CctvResult.Unauthorized
                        !response.isSuccessful -> CctvResult.ServerError
                        else -> parseItsCctvResponse(response.body.string(), latitude, longitude)
                    }
                }
            }
        } catch (e: IOException) {
            coroutineContext.ensureActive()
            CctvResult.NetworkError
        }
    }

    companion object {
        private const val BASE_URL = "https://openapi.its.go.kr:9443/cctvInfo"
        private val SEARCH_RADII = listOf(0.12, 0.25)

        private val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .callTimeout(8, TimeUnit.SECONDS)
                .build()
        }
    }
}

private const val ITS_DEMO_API_KEY = "test"
private const val MAX_CCTV_COUNT = 12
private const val EARTH_RADIUS_KM = 6371.0088

/** 붙여넣기로 섞여 들어간 공백·줄바꿈·탭을 모두 제거한다. */
internal fun normalizeItsApiKey(raw: String): String = raw.filterNot { it.isWhitespace() }

/** 키를 비워 두면 공개 테스트 키를 쓴다. */
internal fun effectiveItsApiKey(raw: String): String = normalizeItsApiKey(raw).ifEmpty { ITS_DEMO_API_KEY }

internal fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * EARTH_RADIUS_KM * asin(min(1.0, sqrt(a)))
}

private fun nearest(items: List<RoadCctv>): List<RoadCctv> = items
    .distinctBy { Triple(it.name, it.latitude, it.longitude) }
    .sortedBy { it.distanceKm }
    .take(MAX_CCTV_COUNT)

/**
 * ITS 응답(JSON)을 해석한다. 숫자가 문자열로 오거나 `data`가 객체 하나로 와도 받아들이고,
 * 좌표나 영상 주소가 없는 항목은 버린다.
 */
internal fun parseItsCctvResponse(body: String, latitude: Double, longitude: Double): CctvResult {
    val root = try {
        Json.parseToJsonElement(body) as? JsonObject
    } catch (e: IllegalArgumentException) {
        // SerializationException 포함
        null
    } ?: return CctvResult.ServerError

    val response = root["response"] as? JsonObject
    if (response == null) {
        val header = root["header"] as? JsonObject
        val message = header?.text("resultMsg").orEmpty()
        return if (message.contains("인증") || message.contains("key", ignoreCase = true)) {
            CctvResult.Unauthorized
        } else {
            CctvResult.ServerError
        }
    }

    val rows = when (val data = response["data"]) {
        is JsonArray -> data.filterIsInstance<JsonObject>()
        is JsonObject -> listOf(data)
        else -> emptyList()
    }
    val items = rows.mapNotNull { row ->
        val url = row.text("cctvurl")?.takeIf {
            it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
        } ?: return@mapNotNull null
        val lat = row.text("coordy")?.toDoubleOrNull() ?: return@mapNotNull null
        val lon = row.text("coordx")?.toDoubleOrNull() ?: return@mapNotNull null
        RoadCctv(
            name = row.text("cctvname")?.removeSuffix(";")?.trim().orEmpty(),
            url = url,
            latitude = lat,
            longitude = lon,
            resolution = row.text("cctvresolution"),
            distanceKm = haversineKm(latitude, longitude, lat, lon)
        )
    }
    return if (items.isEmpty()) CctvResult.Empty else CctvResult.Success(nearest(items))
}

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
