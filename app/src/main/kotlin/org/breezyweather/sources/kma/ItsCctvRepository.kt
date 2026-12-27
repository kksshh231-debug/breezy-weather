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
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import java.io.IOException
import java.io.StringReader
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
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

    /**
     * 그 밖의 서버 오류나 해석할 수 없는 응답.
     * [detail]은 화면에 보여 줄 짧은 진단 문자열로, 좌표·주소·API 키를 담지 않는다.
     */
    data class ServerError(val detail: String? = null) : CctvResult()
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
            // ITS 사양의 type은 ex·its뿐이라, all이 빈 목록을 돌려줘도 나눠서 다시 확인한다
            if (result !is CctvResult.Success) {
                result = merge(
                    result,
                    request(latitude, longitude, radius, key, "ex"),
                    request(latitude, longitude, radius, key, "its")
                )
            }
            if (result !is CctvResult.Empty) return result
        }
        return CctvResult.Empty
    }

    private fun merge(all: CctvResult, ex: CctvResult, its: CctvResult): CctvResult {
        val separate = listOf(ex, its)
        val items = separate
            .filterIsInstance<CctvResult.Success>()
            .flatMap { it.items }
        if (items.isNotEmpty()) return CctvResult.Success(nearest(items))

        val failures = separate.filter { it !is CctvResult.Empty }
        if (failures.isEmpty()) return CctvResult.Empty
        return failures.firstOrNull { it is CctvResult.Unauthorized }
            ?: (listOf(all) + failures).firstOrNull { it is CctvResult.ServerError && it.detail != null }
            ?: failures.first()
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
            .addQueryParameter("minX", coordinate(longitude - radius))
            .addQueryParameter("maxX", coordinate(longitude + radius))
            .addQueryParameter("minY", coordinate(latitude - radius))
            .addQueryParameter("maxY", coordinate(latitude + radius))
            .addQueryParameter("getType", "json")
            .build()
        return try {
            runInterruptible(Dispatchers.IO) {
                val httpRequest = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .build()
                client.newCall(httpRequest).execute().use { response ->
                    when {
                        response.code == 401 || response.code == 403 -> CctvResult.Unauthorized
                        !response.isSuccessful ->
                            itsHttpError(response.body.string(), response.code, apiKey)
                        else -> parseItsCctvResponse(
                            response.body.string(),
                            latitude,
                            longitude,
                            response.code,
                            apiKey
                        )
                    }
                }
            }
        } catch (e: IOException) {
            coroutineContext.ensureActive()
            CctvResult.NetworkError
        }
    }

    private fun coordinate(value: Double): String = String.format(Locale.US, "%.6f", value)

    companion object {
        private const val USER_AGENT = "BreezyKMA"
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

/** 오류 응답의 `header`(JSON 또는 XML) */
private data class ItsHeader(val code: String?, val message: String?) {
    val isAuthError: Boolean
        get() = message.orEmpty().let { it.contains("인증") || it.contains("key", ignoreCase = true) }

    val isFailure: Boolean
        get() = code != null && code.trimStart('0').isNotEmpty()
}

private const val MAX_DETAIL_LENGTH = 40
private val URL_PATTERN = Regex("""[A-Za-z][A-Za-z0-9+.-]*://\S*""")
private val PARAMETER_PATTERN = Regex("""\S+=\S*""")
private val DECIMAL_PATTERN = Regex("""-?\d+\.\d+""")
private val LONG_TOKEN_PATTERN = Regex("""[A-Za-z0-9+/%_-]{20,}""")
private val RESULT_CODE_PATTERN = Regex("""[A-Za-z0-9_-]{1,10}""")
private val ERROR_CODE_PATTERN = Regex("""\b[A-Z]{2,}(?:_[A-Z0-9]+)+\b""")

/** 서버가 보낸 문구에서 주소·파라미터·좌표·키처럼 보이는 부분을 지운다. */
private fun sanitizeItsMessage(message: String, apiKey: String): String {
    var text = message
    if (apiKey.isNotEmpty()) text = text.replace(apiKey, " ", ignoreCase = true)
    listOf(URL_PATTERN, PARAMETER_PATTERN, DECIMAL_PATTERN, LONG_TOKEN_PATTERN).forEach {
        text = it.replace(text, " ")
    }
    return text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        .joinToString(" ")
        .take(MAX_DETAIL_LENGTH)
        .trim()
}

private fun ItsHeader.describe(apiKey: String): String = listOfNotNull(
    code?.takeIf { it != apiKey && RESULT_CODE_PATTERN.matches(it) },
    message?.let { sanitizeItsMessage(it, apiKey) }?.takeIf { it.isNotEmpty() }
).joinToString(" ")

private fun bodyKind(body: String): String {
    val text = body.trimStart('\uFEFF').trimStart()
    return when {
        text.isEmpty() -> "EMPTY"
        text.startsWith("<!DOCTYPE html", ignoreCase = true) || text.startsWith("<html", ignoreCase = true) -> "HTML"
        text.startsWith("<") -> "XML"
        text.startsWith("{") || text.startsWith("[") -> "JSON"
        else -> "TEXT"
    }
}

/** 해석할 수 없는 본문은 종류·HTTP 코드·대문자 오류 코드만 남긴다. 본문 내용은 옮기지 않는다. */
private fun unreadable(body: String, httpCode: Int, apiKey: String): CctvResult.ServerError {
    val errorCode = ERROR_CODE_PATTERN.find(body)?.value
        ?.takeIf { it.length <= MAX_DETAIL_LENGTH && (apiKey.isEmpty() || !it.contains(apiKey)) }
    return CctvResult.ServerError(
        listOfNotNull("${bodyKind(body)} HTTP $httpCode", errorCode).joinToString(" ")
    )
}

private fun headerError(header: ItsHeader, httpCode: Int, apiKey: String): CctvResult =
    if (header.isAuthError) {
        CctvResult.Unauthorized
    } else {
        CctvResult.ServerError("HTTP $httpCode ${header.describe(apiKey)}".trim())
    }

/** 2xx가 아닌 응답. `header`를 읽을 수 있으면 HTTP 코드 뒤에 붙인다. */
private fun itsHttpError(body: String, httpCode: Int, apiKey: String): CctvResult.ServerError {
    val header = if (body.trimStart().startsWith("<")) {
        parseXml(body)?.let { xmlHeader(it) }
    } else {
        parseJsonObject(body)?.let { jsonHeader(it) }
    }
    return CctvResult.ServerError("HTTP $httpCode ${header?.describe(apiKey).orEmpty()}".trim())
}

/**
 * ITS 응답을 해석한다. JSON을 요청해도 XML이 오는 경우가 있어 둘 다 받아들인다.
 * 숫자가 문자열로 오거나 `data`가 객체 하나로 와도 되고, 좌표나 영상 주소가 없는 항목은 버린다.
 */
internal fun parseItsCctvResponse(
    body: String,
    latitude: Double,
    longitude: Double,
    httpCode: Int = 200,
    apiKey: String = "",
): CctvResult {
    if (body.trimStart('\uFEFF').trimStart().startsWith("<")) {
        return parseXmlResponse(body, latitude, longitude, httpCode, apiKey)
    }
    val root = parseJsonObject(body) ?: return unreadable(body, httpCode, apiKey)

    val response = root["response"] as? JsonObject
    val header = jsonHeader(root)
    if (response == null) {
        return header?.let { headerError(it, httpCode, apiKey) } ?: unreadable(body, httpCode, apiKey)
    }

    val rows = when (val data = response["data"]) {
        is JsonArray -> data.filterIsInstance<JsonObject>()
        is JsonObject -> listOf(data)
        else -> emptyList()
    }
    if (rows.isEmpty() && header != null && (header.isAuthError || header.isFailure)) {
        return headerError(header, httpCode, apiKey)
    }
    return toResult(rows.map { row -> { key: String -> row.text(key) } }, latitude, longitude)
}

private fun parseXmlResponse(
    body: String,
    latitude: Double,
    longitude: Double,
    httpCode: Int,
    apiKey: String,
): CctvResult {
    val root = parseXml(body) ?: return unreadable(body, httpCode, apiKey)
    val data = root.getElementsByTagName("data")
    val rows = (0 until data.length).mapNotNull { data.item(it) as? Element }
    val header = xmlHeader(root)
    if (rows.isEmpty()) {
        if (header != null && (header.isAuthError || header.isFailure)) {
            return headerError(header, httpCode, apiKey)
        }
        if (root.tagName != "response") return unreadable(body, httpCode, apiKey)
    }
    return toResult(rows.map { row -> { key: String -> row.childText(key) } }, latitude, longitude)
}

private fun toResult(
    rows: List<(String) -> String?>,
    latitude: Double,
    longitude: Double,
): CctvResult {
    val items = rows.mapNotNull { field ->
        val url = field("cctvurl")?.takeIf {
            it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
        } ?: return@mapNotNull null
        val lat = field("coordy")?.toDoubleOrNull() ?: return@mapNotNull null
        val lon = field("coordx")?.toDoubleOrNull() ?: return@mapNotNull null
        RoadCctv(
            name = field("cctvname")?.removeSuffix(";")?.trim().orEmpty(),
            url = url,
            latitude = lat,
            longitude = lon,
            resolution = field("cctvresolution"),
            distanceKm = haversineKm(latitude, longitude, lat, lon)
        )
    }
    return if (items.isEmpty()) CctvResult.Empty else CctvResult.Success(nearest(items))
}

private fun parseJsonObject(body: String): JsonObject? = try {
    Json.parseToJsonElement(body) as? JsonObject
} catch (e: IllegalArgumentException) {
    // SerializationException 포함
    null
}

private fun jsonHeader(root: JsonObject): ItsHeader? {
    val header = root["header"] as? JsonObject
        ?: (root["response"] as? JsonObject)?.get("header") as? JsonObject
        ?: return null
    return ItsHeader(header.text("resultCode"), header.text("resultMsg"))
}

/** DOCTYPE이 있는 문서(HTML 오류 페이지, 외부 엔티티)는 읽지 않는다. */
private fun parseXml(body: String): Element? {
    if (body.contains("<!DOCTYPE", ignoreCase = true)) return null
    return try {
        DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            // 이미 문자열로 읽었으므로 XML 선언의 encoding은 무시되게 Reader로 넘긴다
            .parse(InputSource(StringReader(body.trimStart('\uFEFF').trim())))
            .documentElement
            ?.takeUnless { it.tagName.equals("html", ignoreCase = true) }
    } catch (e: SAXException) {
        null
    } catch (e: IOException) {
        null
    }
}

private fun xmlHeader(root: Element): ItsHeader? {
    fun first(tag: String) = root.getElementsByTagName(tag).item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
    val code = first("resultCode")
    val message = first("resultMsg")
    return if (code == null && message == null) null else ItsHeader(code, message)
}

private fun Element.childText(tag: String): String? =
    getElementsByTagName(tag).item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
