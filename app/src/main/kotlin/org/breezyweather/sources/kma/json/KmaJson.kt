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

package org.breezyweather.sources.kma.json

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

/*
 * 공공데이터포털(apis.data.go.kr) 응답 공통 형식
 *
 * 정상:  {"response": {"header": {...}, "body": {"items": {...}, ...}}}
 * 오류:  {"OpenAPI_ServiceResponse": {"cmmMsgHeader": {"errMsg": "...", ...}}}
 *
 * JSON 변환 과정에서 항목이 1개면 배열 대신 객체로, 항목이 없으면 빈 문자열로
 * 오는 경우가 있어 아래 직렬화기로 두 경우를 모두 받아들인다.
 */

@Serializable
data class ApiHeader(
    @Serializable(with = LenientStringSerializer::class) val resultCode: String = "",
    @Serializable(with = LenientStringSerializer::class) val resultMsg: String = "",
)

@Serializable
data class OpenApiError(
    val cmmMsgHeader: OpenApiErrorHeader? = null,
)

@Serializable
data class OpenApiErrorHeader(
    val errMsg: String = "",
    val returnAuthMsg: String = "",
    val returnReasonCode: String = "",
) {
    val reason: String
        get() = listOf(returnAuthMsg, errMsg)
            .firstOrNull { it.isNotEmpty() }
            ?: "Unknown error"
}

/*
 * 기상청 단기예보 조회서비스 (초단기실황/초단기예보/단기예보)
 */

@Serializable
data class KmaForecastResponse(
    val response: KmaForecastEnvelope? = null,
    @SerialName("OpenAPI_ServiceResponse") val openApiError: OpenApiError? = null,
)

@Serializable
data class KmaForecastEnvelope(
    val header: ApiHeader? = null,
    val body: KmaForecastBody? = null,
)

@Serializable
data class KmaForecastBody(
    @Serializable(with = KmaForecastItemsSerializer::class)
    val items: List<KmaForecastItem> = emptyList(),
)

@Serializable
data class KmaForecastItem(
    @Serializable(with = LenientStringSerializer::class) val category: String = "",
    @Serializable(with = LenientStringSerializer::class) val fcstDate: String = "",
    @Serializable(with = LenientStringSerializer::class) val fcstTime: String = "",
    @Serializable(with = LenientStringSerializer::class) val fcstValue: String = "",
    /** 초단기실황(getUltraSrtNcst)은 fcstValue 대신 obsrValue로 값을 준다 */
    @Serializable(with = LenientStringSerializer::class) val obsrValue: String = "",
    @Serializable(with = LenientStringSerializer::class) val baseDate: String = "",
    @Serializable(with = LenientStringSerializer::class) val baseTime: String = "",
)

/*
 * 에어코리아 대기오염정보
 */

@Serializable
data class AirQualityResponse(
    val response: AirQualityEnvelope? = null,
    @SerialName("OpenAPI_ServiceResponse") val openApiError: OpenApiError? = null,
)

@Serializable
data class AirQualityEnvelope(
    val header: ApiHeader? = null,
    val body: AirQualityBody? = null,
)

@Serializable
data class AirQualityBody(
    @Serializable(with = AirQualityItemsSerializer::class)
    val items: List<AirQualityItem> = emptyList(),
)

@Serializable
data class AirQualityItem(
    @Serializable(with = LenientStringSerializer::class) val dataTime: String = "",
    @Serializable(with = LenientStringSerializer::class) val stationName: String = "",
    @Serializable(with = LenientStringSerializer::class) val mangName: String = "",
    @Serializable(with = LenientStringSerializer::class) val so2Value: String = "",
    @Serializable(with = LenientStringSerializer::class) val coValue: String = "",
    @Serializable(with = LenientStringSerializer::class) val o3Value: String = "",
    @Serializable(with = LenientStringSerializer::class) val no2Value: String = "",
    @Serializable(with = LenientStringSerializer::class) val pm10Value: String = "",
    @Serializable(with = LenientStringSerializer::class) val pm25Value: String = "",
    @Serializable(with = LenientStringSerializer::class) val khaiValue: String = "",
)

/*
 * 에어코리아 측정소정보 (선택: 측정소 목록에서 가장 가까운 측정소를 고를 때 사용)
 */

@Serializable
data class AirStationResponse(
    val response: AirStationEnvelope? = null,
    @SerialName("OpenAPI_ServiceResponse") val openApiError: OpenApiError? = null,
)

@Serializable
data class AirStationEnvelope(
    val header: ApiHeader? = null,
    val body: AirStationBody? = null,
)

@Serializable
data class AirStationBody(
    @Serializable(with = AirStationItemsSerializer::class)
    val items: List<AirStationItem> = emptyList(),
)

@Serializable
data class AirStationItem(
    @Serializable(with = LenientStringSerializer::class) val stationName: String = "",
    @Serializable(with = LenientStringSerializer::class) val addr: String = "",
    @Serializable(with = LenientStringSerializer::class) val mangName: String = "",
    /** WGS84 위도 */
    @Serializable(with = LenientStringSerializer::class) val dmX: String = "",
    /** WGS84 경도 */
    @Serializable(with = LenientStringSerializer::class) val dmY: String = "",
)

/*
 * 기상청_기상특보 조회서비스 (특보현황조회 getPwnStatus)
 *
 * 정상:  {"response": {"header": {...}, "body": {"items": {"item": [...]}}}}
 * 오류:  {"OpenAPI_ServiceResponse": {"cmmMsgHeader": {...}}}   (활용 미신청 등)
 *
 * t6에는 발표 시점의 특보발효현황이 문장으로 들어 있다.
 */

@Serializable
data class WrnStatusResponse(
    val response: WrnStatusEnvelope? = null,
    @SerialName("OpenAPI_ServiceResponse") val openApiError: OpenApiError? = null,
)

@Serializable
data class WrnStatusEnvelope(
    val header: ApiHeader? = null,
    val body: WrnStatusBody? = null,
)

@Serializable
data class WrnStatusBody(
    @Serializable(with = WrnStatusItemsSerializer::class)
    val items: List<KmaWarningStatusItem> = emptyList(),
)

@Serializable
data class KmaWarningStatusItem(
    /** 발표시각 (yyyyMMddHHmm) */
    @Serializable(with = LenientStringSerializer::class) val tmFc: String = "",
    @Serializable(with = LenientStringSerializer::class) val tmSeq: String = "",
    /** 특보발효현황 시각 (yyyyMMddHHmm) */
    @Serializable(with = LenientStringSerializer::class) val tmEf: String = "",
    /** 특보발효현황 내용: `o 폭염경보 : 울산(울산서부)` 형태 */
    @Serializable(with = LenientStringSerializer::class) val t6: String = "",
    /** 예비특보 발효현황 */
    @Serializable(with = LenientStringSerializer::class) val t7: String = "",
    @Serializable(with = LenientStringSerializer::class) val other: String = "",
)

/*
 * 직렬화기
 */

/**
 * 값이 문자열이든 숫자든 같은 문자열로 받아들인다.
 * 공공데이터포털 API는 같은 필드를 문자열/숫자로 섞어서 돌려주기도 한다.
 */
object LenientStringSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("breezyweather.LenientString", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeString()
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonNull -> ""
            is JsonPrimitive -> element.content
            else -> element.toString()
        }
    }

    override fun serialize(encoder: Encoder, value: String) {
        encoder.encodeString(value)
    }
}

/**
 * 다음 세 가지 형태를 모두 `List<T>`로 읽는다.
 * - `[...]` : 배열
 * - `{"item": [...]}` 또는 `{"item": {...}}` : 항목이 1개일 때 객체로 오는 경우
 * - `""`, `null` : 결과 없음
 */
@OptIn(ExperimentalSerializationApi::class)
abstract class FlexibleItemListSerializer<T : Any>(
    private val elementSerializer: KSerializer<T>,
) : KSerializer<List<T>> {

    private val listSerializer = ListSerializer(elementSerializer)

    override val descriptor: SerialDescriptor = listSerializer.descriptor

    override fun serialize(encoder: Encoder, value: List<T>) {
        listSerializer.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<T> {
        val jsonDecoder = decoder as? JsonDecoder ?: return listSerializer.deserialize(decoder)
        val json = jsonDecoder.json
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonArray -> element.map {
                json.decodeFromJsonElement(elementSerializer, it)
            }

            is JsonObject -> {
                when (val inner = element["item"]) {
                    null, is JsonNull -> emptyList()
                    is JsonArray -> inner.map {
                        json.decodeFromJsonElement(elementSerializer, it)
                    }

                    else -> listOf(json.decodeFromJsonElement(elementSerializer, inner))
                }
            }

            else -> emptyList()
        }
    }
}

object KmaForecastItemsSerializer :
    FlexibleItemListSerializer<KmaForecastItem>(KmaForecastItem.serializer())

object AirQualityItemsSerializer :
    FlexibleItemListSerializer<AirQualityItem>(AirQualityItem.serializer())

object AirStationItemsSerializer :
    FlexibleItemListSerializer<AirStationItem>(AirStationItem.serializer())

object WrnStatusItemsSerializer :
    FlexibleItemListSerializer<KmaWarningStatusItem>(KmaWarningStatusItem.serializer())

/**
 * 응답 헤더에 오류 코드가 실려 온 경우(HTTP 200) 사람이 읽을 수 있는 예외로 바꾼다.
 */
fun KmaForecastResponse.requireItems(): List<KmaForecastItem> {
    openApiError?.cmmMsgHeader?.let { throw SerializationException(it.reason) }
    return response?.body?.items ?: emptyList()
}

fun AirQualityResponse.requireItems(): List<AirQualityItem> {
    openApiError?.cmmMsgHeader?.let { throw SerializationException(it.reason) }
    return response?.body?.items ?: emptyList()
}

fun AirStationResponse.requireItems(): List<AirStationItem> {
    openApiError?.cmmMsgHeader?.let { throw SerializationException(it.reason) }
    return response?.body?.items ?: emptyList()
}

fun WrnStatusResponse.requireItems(): List<KmaWarningStatusItem> {
    openApiError?.cmmMsgHeader?.let { throw SerializationException(it.reason) }
    return response?.body?.items ?: emptyList()
}
