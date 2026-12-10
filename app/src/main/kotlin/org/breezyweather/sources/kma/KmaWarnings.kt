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

import breezyweather.domain.weather.model.Alert
import breezyweather.domain.weather.reference.AlertSeverity
import org.breezyweather.sources.kma.json.KmaWarningStatusItem
import java.util.TimeZone

/**
 * 기상청 특보현황(getPwnStatus)의 `t6`(특보발효현황)을 해석해, 지금 내 위치에 발효 중인 특보만 골라 낸다.
 *
 * t6는 사람이 읽는 문장이라 대략 이런 모양이다.
 *
 * ```
 * o 폭염경보 : 울산(울산서부)
 * o 폭염주의보 : 경기도(안산, 고양, 평택, 안성, 용인남부, 여주동남부), 강원도(춘천)
 * ```
 *
 * 이 파일의 함수는 Android 없이 동작하므로 단위 테스트로 검증한다.
 * (Alert를 만드는 [kmaWarningAlerts]만 Android 색상 코드를 쓴다.)
 */

/** 특보 한 건에 적힌 지역 묶음: `경기도(안산, 고양)` → 부모 경기도, 자식 안산·고양 */
internal data class KmaWarningRegion(
    val parent: String,
    val children: List<String>,
) {
    val text: String
        get() = if (children.isEmpty()) parent else "$parent(${children.joinToString(", ")})"
}

/** t6에서 읽어 낸 특보 한 건 */
internal data class KmaWarning(
    val title: String,
    val kind: String,
    val regions: List<KmaWarningRegion>,
) {
    val severity: AlertSeverity
        get() = when {
            title.contains("중대경보") -> AlertSeverity.EXTREME
            title.endsWith("경보") -> AlertSeverity.SEVERE
            else -> AlertSeverity.MODERATE
        }

    val regionText: String
        get() = regions.joinToString(", ") { it.text }
}

/** 위치의 지역 이름(정규화된 값) */
internal data class KmaLocationRegions(
    val province: String?,
    val locals: Set<String>,
)

/** 특보구역 이름을 비교할 수 있게 다듬는다(도·시·군·구, 남부·북부 같은 꼬리표 제거). */
internal fun normalizeKmaRegionName(raw: String): String {
    var name = raw.substringBefore('(').replace(WHITESPACE_REGEX, "").trim()
    var stripped = true
    while (stripped) {
        stripped = false
        for (suffix in REGION_SUFFIXES) {
            if (name.length > suffix.length + 1 && name.endsWith(suffix)) {
                name = name.dropLast(suffix.length)
                stripped = true
                break
            }
        }
    }
    // '전북자치도'·'전북특별자치도'·'전북'처럼 같은 도를 다르게 적은 이름을 하나로 맞춘다
    return PROVINCE_PREFIXES.firstOrNull { name.startsWith(it.first) }?.second ?: name
}

/**
 * 위치의 시·도와 시·군·구 이름을 특보 필터에 쓸 형태로 만든다.
 * 시·도는 admin1(없으면 city), 시·군·구는 admin2·district·city를 쓴다.
 */
internal fun kmaLocationRegions(
    admin1: String?,
    admin2: String?,
    city: String?,
    district: String?,
): KmaLocationRegions {
    val province = listOfNotNull(admin1, city)
        .map { it.trim() }
        .firstOrNull { it.isNotEmpty() }
        ?.let { normalizeKmaRegionName(it) }
    val locals = listOfNotNull(admin2, district, city)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { normalizeKmaRegionName(it) }
        .toSet()
    return KmaLocationRegions(province, locals)
}

/**
 * t6 문장에서 특보 목록을 읽는다.
 * 예비특보와 특보 종류를 알 수 없는 문장은 버린다.
 */
internal fun parseKmaWarnings(text: String): List<KmaWarning> {
    if (text.isBlank()) return emptyList()
    return text
        .replace('\n', ' ')
        .replace('\r', ' ')
        .split(WARNING_ITEM_REGEX)
        .mapNotNull { item -> parseKmaWarningItem(item.trim()) }
}

private fun parseKmaWarningItem(item: String): KmaWarning? {
    val colon = item.indexOf(':')
    if (colon <= 0) return null
    val title = item.substring(0, colon).replace(WHITESPACE_REGEX, "").trim()
    if (title.isEmpty() || title.contains("예비")) return null
    if (!title.endsWith("경보") && !title.endsWith("주의보")) return null

    val regions = parseKmaWarningRegions(item.substring(colon + 1))
    if (regions.isEmpty()) return null

    val kind = title
        .removeSuffix("경보")
        .removeSuffix("주의보")
        .removeSuffix("중대")
    return KmaWarning(title, kind, regions)
}

/** 지역 목록을 괄호 안 콤마는 살린 채로 나눈다. */
internal fun parseKmaWarningRegions(text: String): List<KmaWarningRegion> {
    val groups = mutableListOf<String>()
    val current = StringBuilder()
    var depth = 0
    for (character in text) {
        when (character) {
            '(' -> {
                depth++
                current.append(character)
            }

            ')' -> {
                if (depth > 0) depth--
                current.append(character)
            }

            ',' -> {
                if (depth == 0) {
                    groups.add(current.toString())
                    current.clear()
                } else {
                    current.append(character)
                }
            }

            else -> current.append(character)
        }
    }
    if (current.isNotBlank()) groups.add(current.toString())

    return groups.mapNotNull { raw ->
        val trimmed = raw.trim().removeSuffix(".").trim()
        if (trimmed.isEmpty()) return@mapNotNull null
        val open = trimmed.indexOf('(')
        if (open < 0) {
            KmaWarningRegion(trimmed, emptyList())
        } else {
            val parent = trimmed.substring(0, open).trim()
            val children = trimmed
                .substring(open + 1)
                .removeSuffix(")")
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (parent.isEmpty()) null else KmaWarningRegion(parent, children)
        }
    }
}

/** 이 특보가 위치에 해당하는지. */
internal fun KmaWarning.matches(location: KmaLocationRegions): Boolean {
    return regions.any { regionMatches(it, location) }
}

private fun regionMatches(region: KmaWarningRegion, location: KmaLocationRegions): Boolean {
    val parent = normalizeKmaRegionName(region.parent)
    val children = region.children.map { normalizeKmaRegionName(it) }
    val provinceMatches = parent == location.province

    return when {
        // 광역시·특별시는 시 전체를 한 구역으로 발표하므로 시 이름만 맞으면 된다
        parent in METRO_REGIONS -> provinceMatches
        children.isEmpty() -> provinceMatches || parent in location.locals
        provinceMatches && children.any { it in location.locals } -> true
        // 시·군 이름이 곧 특보구역인 경우(예: 안산시(단원구, 상록구))
        parent in location.locals -> true
        else -> false
    }
}

/**
 * 특보현황 응답에서 지금 발효 중인 특보만 골라 위치에 해당하는 것을 남긴다.
 * 같은 종류(폭염 등)에 경보와 주의보가 함께 적혀 있으면 더 강한 쪽만 남긴다.
 */
internal fun activeKmaWarnings(
    items: List<KmaWarningStatusItem>,
    location: KmaLocationRegions,
): List<KmaWarning> {
    val latest = items.maxByOrNull { it.tmEf.ifEmpty { it.tmFc } } ?: return emptyList()
    return parseKmaWarnings(latest.t6)
        .filter { it.matches(location) }
        .groupBy { it.kind }
        .mapNotNull { (_, warnings) -> warnings.maxByOrNull { it.severity.id } }
        .sortedByDescending { it.severity.id }
}

/** 발효 중인 특보를 앱의 알림(Alert)으로 바꾼다. */
internal fun kmaWarningAlerts(
    items: List<KmaWarningStatusItem>,
    location: KmaLocationRegions,
    timeZone: TimeZone,
): List<Alert> {
    val warnings = activeKmaWarnings(items, location)
    if (warnings.isEmpty()) return emptyList()

    val latest = items.maxByOrNull { it.tmEf.ifEmpty { it.tmFc } } ?: return emptyList()
    val startDate = if (latest.tmEf.length >= 12) {
        kmaDate(latest.tmEf.substring(0, 8), latest.tmEf.substring(8, 12), timeZone)
    } else {
        null
    }

    return warnings.map { warning ->
        Alert(
            alertId = "kma-${warning.kind}-${latest.tmEf}",
            startDate = startDate,
            headline = warning.title,
            description = warning.regionText,
            source = "기상청",
            severity = warning.severity,
            color = Alert.colorFromSeverity(warning.severity)
        )
    }
}

private val WHITESPACE_REGEX = Regex("\\s+")

/**
 * `o 폭염경보 : ...` 처럼 특보 제목 앞에 붙는 글머리에서 문장을 나눈다.
 * (줄바꿈·공백 유무, ○·ㅇ 글머리도 받아들인다)
 */
private val WARNING_ITEM_REGEX = Regex("""\s*[o○ㅇ]\s*(?=[가-힣]+\s*(?:경보|주의보)\s*:)""")

/** 특보구역 이름에서 떼어 내는 꼬리표 */
private val REGION_SUFFIXES = listOf(
    "특별자치시", "특별자치도", "특별시", "광역시", "자치도", "도", "시", "군", "구",
    "동남부", "서남부", "남부", "북부", "동부", "서부", "중부", "평지", "산지", "중산간"
)

/** 시·도 이름을 짧은 표준형으로 맞춘다(긴 이름을 앞에 둔다) */
private val PROVINCE_PREFIXES = listOf(
    "충청북" to "충북",
    "충청남" to "충남",
    "전라북" to "전북",
    "전라남" to "전남",
    "경상북" to "경북",
    "경상남" to "경남",
    "서울" to "서울",
    "부산" to "부산",
    "대구" to "대구",
    "인천" to "인천",
    "광주" to "광주",
    "대전" to "대전",
    "울산" to "울산",
    "세종" to "세종",
    "경기" to "경기",
    "강원" to "강원",
    "충북" to "충북",
    "충남" to "충남",
    "전북" to "전북",
    "전남" to "전남",
    "경북" to "경북",
    "경남" to "경남",
    "제주" to "제주"
)

private val METRO_REGIONS = setOf("서울", "부산", "대구", "인천", "광주", "대전", "울산", "세종")
