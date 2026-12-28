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

/**
 * 대한민국 행정구역의 한글 이름과 대표 좌표.
 *
 * 왜 앱에 넣어 두는가: 기본 검색 소스(Open-Meteo)는 `태백`, `삼척`, `춘천` 같은
 * 시·군·구를 빠뜨리고, Nominatim은 시간대가 비어 있어 위치를 추가할 수 없다.
 * 그래서 기상청 소스가 직접 이 목록에서 찾는다.
 *
 * - 16개 시·도, 229개 기초자치단체(자치구 70 · 시 77 · 군 82), 39개 일반구.
 * - 2026년 7월 1일 전남광주통합특별시 출범(전라남도 + 광주광역시 통합)과
 *   인천 제물포구·영종구·서해구·검단구, 화성 동탄구·만세구·병점구·효행구를 반영했다.
 * - 좌표는 시청·군청·구청 등 행정 중심지(OpenStreetMap 행정경계와 관청 노드)를 쓰고,
 *   관청 좌표가 없는 곳은 위키데이터 좌표를 썼다. 모두 역지오코딩으로 소속 행정구역을
 *   확인했으므로 해당 시·군·구 안의 점이다.
 * - 좌표계는 WGS84, 소수점 6자리(약 0.1m)까지.
 */
internal enum class KmaPlaceLevel {
    PROVINCE,
    CITY,
    COUNTY,
    DISTRICT,
    SUB_DISTRICT,
}

/**
 * @property name 화면에 보여 줄 행정구역 이름(예: `태백시`, `서구`)
 * @property level 시·도 / 시 / 군 / 자치구 / 일반구
 * @property province 소속 시·도(예: `강원특별자치도`). 시·도 자신이면 자기 이름
 * @property city 일반구가 속한 시(예: `성남시`). 일반구가 아니면 null
 */
internal data class KmaPlace(
    val name: String,
    val level: KmaPlaceLevel,
    val province: String,
    val city: String?,
    val latitude: Double,
    val longitude: Double,
)

/**
 * 내장 행정구역 목록과 한글 검색.
 *
 * 접미사(시·군·구·도)를 붙이거나 생략해도, 시·도를 앞이나 뒤에 붙여도 찾는다.
 * 예: `태백`, `태백시`, `강원 태백`, `광주 서구`, `부산 해운대`, `경기 광주`
 */
internal object KmaLocations {

    private val places = listOf(
        KmaPlace("서울특별시", KmaPlaceLevel.PROVINCE, "서울특별시", null, 37.566690, 126.978422),
        KmaPlace("강남구", KmaPlaceLevel.DISTRICT, "서울특별시", "강남구", 37.517554, 127.047517),
        KmaPlace("강동구", KmaPlaceLevel.DISTRICT, "서울특별시", "강동구", 37.530135, 127.123839),
        KmaPlace("강북구", KmaPlaceLevel.DISTRICT, "서울특별시", "강북구", 37.639720, 127.025688),
        KmaPlace("강서구", KmaPlaceLevel.DISTRICT, "서울특별시", "강서구", 37.550961, 126.849571),
        KmaPlace("관악구", KmaPlaceLevel.DISTRICT, "서울특별시", "관악구", 37.478244, 126.951512),
        KmaPlace("광진구", KmaPlaceLevel.DISTRICT, "서울특별시", "광진구", 37.536324, 127.087795),
        KmaPlace("구로구", KmaPlaceLevel.DISTRICT, "서울특별시", "구로구", 37.502588, 126.883883),
        KmaPlace("금천구", KmaPlaceLevel.DISTRICT, "서울특별시", "금천구", 37.456885, 126.895348),
        KmaPlace("노원구", KmaPlaceLevel.DISTRICT, "서울특별시", "노원구", 37.654402, 127.056428),
        KmaPlace("도봉구", KmaPlaceLevel.DISTRICT, "서울특별시", "도봉구", 37.668769, 127.046491),
        KmaPlace("동대문구", KmaPlaceLevel.DISTRICT, "서울특별시", "동대문구", 37.574407, 127.039945),
        KmaPlace("동작구", KmaPlaceLevel.DISTRICT, "서울특별시", "동작구", 37.504218, 126.940251),
        KmaPlace("마포구", KmaPlaceLevel.DISTRICT, "서울특별시", "마포구", 37.566330, 126.901698),
        KmaPlace("서대문구", KmaPlaceLevel.DISTRICT, "서울특별시", "서대문구", 37.579182, 126.936798),
        KmaPlace("서초구", KmaPlaceLevel.DISTRICT, "서울특별시", "서초구", 37.483609, 127.032774),
        KmaPlace("성동구", KmaPlaceLevel.DISTRICT, "서울특별시", "성동구", 37.563404, 127.036906),
        KmaPlace("성북구", KmaPlaceLevel.DISTRICT, "서울특별시", "성북구", 37.589407, 127.016764),
        KmaPlace("송파구", KmaPlaceLevel.DISTRICT, "서울특별시", "송파구", 37.514475, 127.105994),
        KmaPlace("양천구", KmaPlaceLevel.DISTRICT, "서울특별시", "양천구", 37.517115, 126.866531),
        KmaPlace("영등포구", KmaPlaceLevel.DISTRICT, "서울특별시", "영등포구", 37.526372, 126.896257),
        KmaPlace("용산구", KmaPlaceLevel.DISTRICT, "서울특별시", "용산구", 37.532414, 126.990447),
        KmaPlace("은평구", KmaPlaceLevel.DISTRICT, "서울특별시", "은평구", 37.602785, 126.929182),
        KmaPlace("종로구", KmaPlaceLevel.DISTRICT, "서울특별시", "종로구", 37.572916, 126.979378),
        KmaPlace("중구", KmaPlaceLevel.DISTRICT, "서울특별시", "중구", 37.563758, 126.997566),
        KmaPlace("중랑구", KmaPlaceLevel.DISTRICT, "서울특별시", "중랑구", 37.606494, 127.092786),
        KmaPlace("부산광역시", KmaPlaceLevel.PROVINCE, "부산광역시", null, 35.179942, 129.075205),
        KmaPlace("강서구", KmaPlaceLevel.DISTRICT, "부산광역시", "강서구", 35.206944, 128.980556),
        KmaPlace("금정구", KmaPlaceLevel.DISTRICT, "부산광역시", "금정구", 35.241667, 129.091667),
        KmaPlace("기장군", KmaPlaceLevel.COUNTY, "부산광역시", "기장군", 35.244380, 129.222308),
        KmaPlace("남구", KmaPlaceLevel.DISTRICT, "부산광역시", "남구", 35.136541, 129.084419),
        KmaPlace("동구", KmaPlaceLevel.DISTRICT, "부산광역시", "동구", 35.129356, 129.045314),
        KmaPlace("동래구", KmaPlaceLevel.DISTRICT, "부산광역시", "동래구", 35.196420, 129.093570),
        KmaPlace("부산진구", KmaPlaceLevel.DISTRICT, "부산광역시", "부산진구", 35.162847, 129.053123),
        KmaPlace("북구", KmaPlaceLevel.DISTRICT, "부산광역시", "북구", 35.197232, 128.990909),
        KmaPlace("사상구", KmaPlaceLevel.DISTRICT, "부산광역시", "사상구", 35.151111, 128.990000),
        KmaPlace("사하구", KmaPlaceLevel.DISTRICT, "부산광역시", "사하구", 35.101667, 128.972222),
        KmaPlace("서구", KmaPlaceLevel.DISTRICT, "부산광역시", "서구", 35.097783, 129.023659),
        KmaPlace("수영구", KmaPlaceLevel.DISTRICT, "부산광역시", "수영구", 35.145477, 129.113068),
        KmaPlace("연제구", KmaPlaceLevel.DISTRICT, "부산광역시", "연제구", 35.176208, 129.079720),
        KmaPlace("영도구", KmaPlaceLevel.DISTRICT, "부산광역시", "영도구", 35.091271, 129.067888),
        KmaPlace("중구", KmaPlaceLevel.DISTRICT, "부산광역시", "중구", 35.106242, 129.032366),
        KmaPlace("해운대구", KmaPlaceLevel.DISTRICT, "부산광역시", "해운대구", 35.163136, 129.163565),
        KmaPlace("대구광역시", KmaPlaceLevel.PROVINCE, "대구광역시", null, 35.871455, 128.601489),
        KmaPlace("군위군", KmaPlaceLevel.COUNTY, "대구광역시", "군위군", 36.243012, 128.572937),
        KmaPlace("남구", KmaPlaceLevel.DISTRICT, "대구광역시", "남구", 35.845818, 128.597701),
        KmaPlace("달서구", KmaPlaceLevel.DISTRICT, "대구광역시", "달서구", 35.829873, 128.532776),
        KmaPlace("달성군", KmaPlaceLevel.COUNTY, "대구광역시", "달성군", 35.774582, 128.431445),
        KmaPlace("동구", KmaPlaceLevel.DISTRICT, "대구광역시", "동구", 35.886576, 128.635613),
        KmaPlace("북구", KmaPlaceLevel.DISTRICT, "대구광역시", "북구", 35.885643, 128.582840),
        KmaPlace("서구", KmaPlaceLevel.DISTRICT, "대구광역시", "서구", 35.871725, 128.559166),
        KmaPlace("수성구", KmaPlaceLevel.DISTRICT, "대구광역시", "수성구", 35.858083, 128.631192),
        KmaPlace("중구", KmaPlaceLevel.DISTRICT, "대구광역시", "중구", 35.869284, 128.606197),
        KmaPlace("인천광역시", KmaPlaceLevel.PROVINCE, "인천광역시", null, 37.455954, 126.705197),
        KmaPlace("강화군", KmaPlaceLevel.COUNTY, "인천광역시", "강화군", 37.746563, 126.487971),
        KmaPlace("검단구", KmaPlaceLevel.DISTRICT, "인천광역시", "검단구", 37.591504, 126.681640),
        KmaPlace("계양구", KmaPlaceLevel.DISTRICT, "인천광역시", "계양구", 37.536944, 126.737778),
        KmaPlace("남동구", KmaPlaceLevel.DISTRICT, "인천광역시", "남동구", 37.447370, 126.731422),
        KmaPlace("미추홀구", KmaPlaceLevel.DISTRICT, "인천광역시", "미추홀구", 37.463805, 126.650463),
        KmaPlace("부평구", KmaPlaceLevel.DISTRICT, "인천광역시", "부평구", 37.507094, 126.721845),
        KmaPlace("서해구", KmaPlaceLevel.DISTRICT, "인천광역시", "서해구", 37.545408, 126.676050),
        KmaPlace("연수구", KmaPlaceLevel.DISTRICT, "인천광역시", "연수구", 37.409780, 126.678183),
        KmaPlace("영종구", KmaPlaceLevel.DISTRICT, "인천광역시", "영종구", 37.449911, 126.454737),
        KmaPlace("옹진군", KmaPlaceLevel.COUNTY, "인천광역시", "옹진군", 37.446690, 126.636761),
        KmaPlace("제물포구", KmaPlaceLevel.DISTRICT, "인천광역시", "제물포구", 37.465268, 126.614212),
        KmaPlace("대전광역시", KmaPlaceLevel.PROVINCE, "대전광역시", null, 36.350442, 127.384735),
        KmaPlace("대덕구", KmaPlaceLevel.DISTRICT, "대전광역시", "대덕구", 36.346389, 127.415833),
        KmaPlace("동구", KmaPlaceLevel.DISTRICT, "대전광역시", "동구", 36.311944, 127.455043),
        KmaPlace("서구", KmaPlaceLevel.DISTRICT, "대전광역시", "서구", 36.355489, 127.383794),
        KmaPlace("유성구", KmaPlaceLevel.DISTRICT, "대전광역시", "유성구", 36.362230, 127.356274),
        KmaPlace("중구", KmaPlaceLevel.DISTRICT, "대전광역시", "중구", 36.325609, 127.421225),
        KmaPlace("울산광역시", KmaPlaceLevel.PROVINCE, "울산광역시", null, 35.539508, 129.311252),
        KmaPlace("남구", KmaPlaceLevel.DISTRICT, "울산광역시", "남구", 35.540000, 129.330000),
        KmaPlace("동구", KmaPlaceLevel.DISTRICT, "울산광역시", "동구", 35.504896, 129.416707),
        KmaPlace("북구", KmaPlaceLevel.DISTRICT, "울산광역시", "북구", 35.582718, 129.361296),
        KmaPlace("울주군", KmaPlaceLevel.COUNTY, "울산광역시", "울주군", 35.521909, 129.242120),
        KmaPlace("중구", KmaPlaceLevel.DISTRICT, "울산광역시", "중구", 35.569473, 129.332732),
        KmaPlace("세종특별자치시", KmaPlaceLevel.PROVINCE, "세종특별자치시", null, 36.480078, 127.288904),
        KmaPlace("경기도", KmaPlaceLevel.PROVINCE, "경기도", null, 37.288938, 127.053745),
        KmaPlace("가평군", KmaPlaceLevel.COUNTY, "경기도", "가평군", 37.831389, 127.513889),
        KmaPlace("고양시", KmaPlaceLevel.CITY, "경기도", "고양시", 37.658411, 126.831940),
        KmaPlace("과천시", KmaPlaceLevel.CITY, "경기도", "과천시", 37.429214, 126.987608),
        KmaPlace("광명시", KmaPlaceLevel.CITY, "경기도", "광명시", 37.478556, 126.864643),
        KmaPlace("광주시", KmaPlaceLevel.CITY, "경기도", "광주시", 37.429348, 127.255115),
        KmaPlace("구리시", KmaPlaceLevel.CITY, "경기도", "구리시", 37.594347, 127.129643),
        KmaPlace("군포시", KmaPlaceLevel.CITY, "경기도", "군포시", 37.361454, 126.935380),
        KmaPlace("김포시", KmaPlaceLevel.CITY, "경기도", "김포시", 37.615203, 126.715518),
        KmaPlace("남양주시", KmaPlaceLevel.CITY, "경기도", "남양주시", 37.636667, 127.214167),
        KmaPlace("동두천시", KmaPlaceLevel.CITY, "경기도", "동두천시", 37.903569, 127.060483),
        KmaPlace("부천시", KmaPlaceLevel.CITY, "경기도", "부천시", 37.503546, 126.766045),
        KmaPlace("성남시", KmaPlaceLevel.CITY, "경기도", "성남시", 37.420094, 127.126610),
        KmaPlace("수원시", KmaPlaceLevel.CITY, "경기도", "수원시", 37.263628, 127.028757),
        KmaPlace("시흥시", KmaPlaceLevel.CITY, "경기도", "시흥시", 37.380204, 126.802957),
        KmaPlace("안산시", KmaPlaceLevel.CITY, "경기도", "안산시", 37.322000, 126.830810),
        KmaPlace("안성시", KmaPlaceLevel.CITY, "경기도", "안성시", 37.008086, 127.279769),
        KmaPlace("안양시", KmaPlaceLevel.CITY, "경기도", "안양시", 37.394287, 126.956868),
        KmaPlace("양주시", KmaPlaceLevel.CITY, "경기도", "양주시", 37.785275, 127.045837),
        KmaPlace("양평군", KmaPlaceLevel.COUNTY, "경기도", "양평군", 37.493317, 127.503812),
        KmaPlace("여주시", KmaPlaceLevel.CITY, "경기도", "여주시", 37.293889, 127.638333),
        KmaPlace("연천군", KmaPlaceLevel.COUNTY, "경기도", "연천군", 38.096433, 127.075038),
        KmaPlace("오산시", KmaPlaceLevel.CITY, "경기도", "오산시", 37.149856, 127.077485),
        KmaPlace("용인시", KmaPlaceLevel.CITY, "경기도", "용인시", 37.241093, 127.177640),
        KmaPlace("의왕시", KmaPlaceLevel.CITY, "경기도", "의왕시", 37.344749, 126.968237),
        KmaPlace("의정부시", KmaPlaceLevel.CITY, "경기도", "의정부시", 37.738084, 127.034404),
        KmaPlace("이천시", KmaPlaceLevel.CITY, "경기도", "이천시", 37.272213, 127.435126),
        KmaPlace("파주시", KmaPlaceLevel.CITY, "경기도", "파주시", 37.759837, 126.780196),
        KmaPlace("평택시", KmaPlaceLevel.CITY, "경기도", "평택시", 36.992305, 127.112658),
        KmaPlace("포천시", KmaPlaceLevel.CITY, "경기도", "포천시", 37.894931, 127.200352),
        KmaPlace("하남시", KmaPlaceLevel.CITY, "경기도", "하남시", 37.539167, 127.214722),
        KmaPlace("화성시", KmaPlaceLevel.CITY, "경기도", "화성시", 37.199042, 126.831468),
        KmaPlace("덕양구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "고양시", 37.637468, 126.832324),
        KmaPlace("일산동구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "고양시", 37.657824, 126.775186),
        KmaPlace("일산서구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "고양시", 37.678029, 126.745368),
        KmaPlace("소사구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "부천시", 37.479615, 126.800246),
        KmaPlace("오정구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "부천시", 37.527967, 126.795322),
        KmaPlace("원미구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "부천시", 37.497546, 126.785820),
        KmaPlace("분당구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "성남시", 37.382697, 127.118814),
        KmaPlace("수정구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "성남시", 37.450410, 127.145608),
        KmaPlace("중원구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "성남시", 37.431091, 127.136406),
        KmaPlace("권선구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "수원시", 37.256997, 126.971167),
        KmaPlace("영통구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "수원시", 37.258676, 127.045890),
        KmaPlace("장안구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "수원시", 37.303564, 127.009696),
        KmaPlace("팔달구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "수원시", 37.282529, 127.019981),
        KmaPlace("단원구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "안산시", 37.320925, 126.815332),
        KmaPlace("상록구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "안산시", 37.301066, 126.846630),
        KmaPlace("동안구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "안양시", 37.391875, 126.952786),
        KmaPlace("만안구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "안양시", 37.386635, 126.932392),
        KmaPlace("기흥구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "용인시", 37.280484, 127.114707),
        KmaPlace("수지구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "용인시", 37.322537, 127.094755),
        KmaPlace("처인구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "용인시", 37.234416, 127.201516),
        KmaPlace("동탄구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "화성시", 37.197231, 127.096721),
        KmaPlace("만세구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "화성시", 37.136217, 126.924772),
        KmaPlace("병점구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "화성시", 37.208043, 127.036098),
        KmaPlace("효행구", KmaPlaceLevel.SUB_DISTRICT, "경기도", "화성시", 37.209083, 126.959286),
        KmaPlace("강원특별자치도", KmaPlaceLevel.PROVINCE, "강원특별자치도", null, 37.885325, 127.730259),
        KmaPlace("강릉시", KmaPlaceLevel.CITY, "강원특별자치도", "강릉시", 37.751937, 128.875865),
        KmaPlace("고성군", KmaPlaceLevel.COUNTY, "강원특별자치도", "고성군", 38.380647, 128.467889),
        KmaPlace("동해시", KmaPlaceLevel.CITY, "강원특별자치도", "동해시", 37.524763, 129.114492),
        KmaPlace("삼척시", KmaPlaceLevel.CITY, "강원특별자치도", "삼척시", 37.449882, 129.165182),
        KmaPlace("속초시", KmaPlaceLevel.CITY, "강원특별자치도", "속초시", 38.207340, 128.592023),
        KmaPlace("양구군", KmaPlaceLevel.COUNTY, "강원특별자치도", "양구군", 38.110009, 127.990081),
        KmaPlace("양양군", KmaPlaceLevel.COUNTY, "강원특별자치도", "양양군", 38.075494, 128.619005),
        KmaPlace("영월군", KmaPlaceLevel.COUNTY, "강원특별자치도", "영월군", 37.183696, 128.461839),
        KmaPlace("원주시", KmaPlaceLevel.CITY, "강원특별자치도", "원주시", 37.341968, 127.919625),
        KmaPlace("인제군", KmaPlaceLevel.COUNTY, "강원특별자치도", "인제군", 38.069734, 128.170451),
        KmaPlace("정선군", KmaPlaceLevel.COUNTY, "강원특별자치도", "정선군", 37.380616, 128.660848),
        KmaPlace("철원군", KmaPlaceLevel.COUNTY, "강원특별자치도", "철원군", 38.146775, 127.313386),
        KmaPlace("춘천시", KmaPlaceLevel.CITY, "강원특별자치도", "춘천시", 37.882075, 127.733270),
        KmaPlace("태백시", KmaPlaceLevel.CITY, "강원특별자치도", "태백시", 37.164097, 128.985772),
        KmaPlace("평창군", KmaPlaceLevel.COUNTY, "강원특별자치도", "평창군", 37.370769, 128.390204),
        KmaPlace("홍천군", KmaPlaceLevel.COUNTY, "강원특별자치도", "홍천군", 37.697223, 127.888761),
        KmaPlace("화천군", KmaPlaceLevel.COUNTY, "강원특별자치도", "화천군", 38.106145, 127.708213),
        KmaPlace("횡성군", KmaPlaceLevel.COUNTY, "강원특별자치도", "횡성군", 37.491740, 127.985120),
        KmaPlace("충청북도", KmaPlaceLevel.PROVINCE, "충청북도", null, 36.635455, 127.491469),
        KmaPlace("괴산군", KmaPlaceLevel.COUNTY, "충청북도", "괴산군", 36.815346, 127.786650),
        KmaPlace("단양군", KmaPlaceLevel.COUNTY, "충청북도", "단양군", 36.984659, 128.365573),
        KmaPlace("보은군", KmaPlaceLevel.COUNTY, "충청북도", "보은군", 36.489415, 127.729572),
        KmaPlace("영동군", KmaPlaceLevel.COUNTY, "충청북도", "영동군", 36.175023, 127.783432),
        KmaPlace("옥천군", KmaPlaceLevel.COUNTY, "충청북도", "옥천군", 36.306508, 127.571480),
        KmaPlace("음성군", KmaPlaceLevel.COUNTY, "충청북도", "음성군", 36.940203, 127.690481),
        KmaPlace("제천시", KmaPlaceLevel.CITY, "충청북도", "제천시", 37.132627, 128.191001),
        KmaPlace("증평군", KmaPlaceLevel.COUNTY, "충청북도", "증평군", 36.785330, 127.581514),
        KmaPlace("진천군", KmaPlaceLevel.COUNTY, "충청북도", "진천군", 36.855427, 127.435775),
        KmaPlace("청주시", KmaPlaceLevel.CITY, "충청북도", "청주시", 36.642459, 127.489043),
        KmaPlace("충주시", KmaPlaceLevel.CITY, "충청북도", "충주시", 36.991018, 127.926026),
        KmaPlace("상당구", KmaPlaceLevel.SUB_DISTRICT, "충청북도", "청주시", 36.589941, 127.507194),
        KmaPlace("서원구", KmaPlaceLevel.SUB_DISTRICT, "충청북도", "청주시", 36.637662, 127.469897),
        KmaPlace("청원구", KmaPlaceLevel.SUB_DISTRICT, "충청북도", "청주시", 36.651449, 127.486635),
        KmaPlace("흥덕구", KmaPlaceLevel.SUB_DISTRICT, "충청북도", "청주시", 36.628997, 127.375871),
        KmaPlace("충청남도", KmaPlaceLevel.PROVINCE, "충청남도", null, 36.659039, 126.672844),
        KmaPlace("계룡시", KmaPlaceLevel.CITY, "충청남도", "계룡시", 36.274530, 127.248598),
        KmaPlace("공주시", KmaPlaceLevel.CITY, "충청남도", "공주시", 36.446763, 127.119204),
        KmaPlace("금산군", KmaPlaceLevel.COUNTY, "충청남도", "금산군", 36.108899, 127.488052),
        KmaPlace("논산시", KmaPlaceLevel.CITY, "충청남도", "논산시", 36.187279, 127.098687),
        KmaPlace("당진시", KmaPlaceLevel.CITY, "충청남도", "당진시", 36.889953, 126.645766),
        KmaPlace("보령시", KmaPlaceLevel.CITY, "충청남도", "보령시", 36.333665, 126.612758),
        KmaPlace("부여군", KmaPlaceLevel.COUNTY, "충청남도", "부여군", 36.275468, 126.910016),
        KmaPlace("서산시", KmaPlaceLevel.CITY, "충청남도", "서산시", 36.784910, 126.450364),
        KmaPlace("서천군", KmaPlaceLevel.COUNTY, "충청남도", "서천군", 36.078139, 126.702948),
        KmaPlace("아산시", KmaPlaceLevel.CITY, "충청남도", "아산시", 36.789944, 127.002558),
        KmaPlace("예산군", KmaPlaceLevel.COUNTY, "충청남도", "예산군", 36.680874, 126.845091),
        KmaPlace("천안시", KmaPlaceLevel.CITY, "충청남도", "천안시", 36.815138, 127.114031),
        KmaPlace("청양군", KmaPlaceLevel.COUNTY, "충청남도", "청양군", 36.459202, 126.802244),
        KmaPlace("태안군", KmaPlaceLevel.COUNTY, "충청남도", "태안군", 36.745656, 126.298008),
        KmaPlace("홍성군", KmaPlaceLevel.COUNTY, "충청남도", "홍성군", 36.601308, 126.660774),
        KmaPlace("동남구", KmaPlaceLevel.SUB_DISTRICT, "충청남도", "천안시", 36.806782, 127.150755),
        KmaPlace("서북구", KmaPlaceLevel.SUB_DISTRICT, "충청남도", "천안시", 36.878448, 127.155073),
        KmaPlace("전북특별자치도", KmaPlaceLevel.PROVINCE, "전북특별자치도", null, 35.820120, 127.109003),
        KmaPlace("고창군", KmaPlaceLevel.COUNTY, "전북특별자치도", "고창군", 35.435808, 126.702097),
        KmaPlace("군산시", KmaPlaceLevel.CITY, "전북특별자치도", "군산시", 35.967689, 126.736872),
        KmaPlace("김제시", KmaPlaceLevel.CITY, "전북특별자치도", "김제시", 35.801667, 126.888889),
        KmaPlace("남원시", KmaPlaceLevel.CITY, "전북특별자치도", "남원시", 35.416393, 127.390326),
        KmaPlace("무주군", KmaPlaceLevel.COUNTY, "전북특별자치도", "무주군", 36.006842, 127.660772),
        KmaPlace("부안군", KmaPlaceLevel.COUNTY, "전북특별자치도", "부안군", 35.731782, 126.733232),
        KmaPlace("순창군", KmaPlaceLevel.COUNTY, "전북특별자치도", "순창군", 35.374477, 127.137321),
        KmaPlace("완주군", KmaPlaceLevel.COUNTY, "전북특별자치도", "완주군", 35.904520, 127.161966),
        KmaPlace("익산시", KmaPlaceLevel.CITY, "전북특별자치도", "익산시", 35.948587, 126.957679),
        KmaPlace("임실군", KmaPlaceLevel.COUNTY, "전북특별자치도", "임실군", 35.617789, 127.289108),
        KmaPlace("장수군", KmaPlaceLevel.COUNTY, "전북특별자치도", "장수군", 35.647319, 127.521312),
        KmaPlace("전주시", KmaPlaceLevel.CITY, "전북특별자치도", "전주시", 35.824542, 127.147807),
        KmaPlace("정읍시", KmaPlaceLevel.CITY, "전북특별자치도", "정읍시", 35.569921, 126.856011),
        KmaPlace("진안군", KmaPlaceLevel.COUNTY, "전북특별자치도", "진안군", 35.791663, 127.424812),
        KmaPlace("덕진구", KmaPlaceLevel.SUB_DISTRICT, "전북특별자치도", "전주시", 35.829387, 127.134456),
        KmaPlace("완산구", KmaPlaceLevel.SUB_DISTRICT, "전북특별자치도", "전주시", 35.812286, 127.121007),
        KmaPlace("전남광주통합특별시", KmaPlaceLevel.PROVINCE, "전남광주통합특별시", null, 35.159465, 126.849407),
        KmaPlace("강진군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "강진군", 34.642008, 126.767169),
        KmaPlace("고흥군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "고흥군", 34.604342, 127.275734),
        KmaPlace("곡성군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "곡성군", 35.281812, 127.291870),
        KmaPlace("광산구", KmaPlaceLevel.DISTRICT, "전남광주통합특별시", "광산구", 35.139531, 126.793717),
        KmaPlace("광양시", KmaPlaceLevel.CITY, "전남광주통합특별시", "광양시", 34.940612, 127.695953),
        KmaPlace("구례군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "구례군", 35.202525, 127.462903),
        KmaPlace("나주시", KmaPlaceLevel.CITY, "전남광주통합특별시", "나주시", 35.016066, 126.710837),
        KmaPlace("남구", KmaPlaceLevel.DISTRICT, "전남광주통합특별시", "남구", 35.132827, 126.902435),
        KmaPlace("담양군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "담양군", 35.291380, 126.986418),
        KmaPlace("동구", KmaPlaceLevel.DISTRICT, "전남광주통합특별시", "동구", 35.146127, 126.923157),
        KmaPlace("목포시", KmaPlaceLevel.CITY, "전남광주통합특별시", "목포시", 34.811518, 126.391785),
        KmaPlace("무안군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "무안군", 34.990455, 126.481656),
        KmaPlace("보성군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "보성군", 34.771502, 127.080063),
        KmaPlace("북구", KmaPlaceLevel.DISTRICT, "전남광주통합특별시", "북구", 35.174320, 126.912085),
        KmaPlace("서구", KmaPlaceLevel.DISTRICT, "전남광주통합특별시", "서구", 35.151947, 126.890027),
        KmaPlace("순천시", KmaPlaceLevel.CITY, "전남광주통합특별시", "순천시", 34.950659, 127.487280),
        KmaPlace("신안군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "신안군", 34.833575, 126.351405),
        KmaPlace("여수시", KmaPlaceLevel.CITY, "전남광주통합특별시", "여수시", 34.760526, 127.662257),
        KmaPlace("영광군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "영광군", 35.277223, 126.512007),
        KmaPlace("영암군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "영암군", 34.800232, 126.696823),
        KmaPlace("완도군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "완도군", 34.310995, 126.755111),
        KmaPlace("장성군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "장성군", 35.301947, 126.784870),
        KmaPlace("장흥군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "장흥군", 34.681663, 126.907054),
        KmaPlace("진도군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "진도군", 34.486808, 126.263527),
        KmaPlace("함평군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "함평군", 35.065965, 126.516682),
        KmaPlace("해남군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "해남군", 34.573952, 126.599512),
        KmaPlace("화순군", KmaPlaceLevel.COUNTY, "전남광주통합특별시", "화순군", 35.064319, 126.986448),
        KmaPlace("경상북도", KmaPlaceLevel.PROVINCE, "경상북도", null, 36.575917, 128.506012),
        KmaPlace("경산시", KmaPlaceLevel.CITY, "경상북도", "경산시", 35.825093, 128.741514),
        KmaPlace("경주시", KmaPlaceLevel.CITY, "경상북도", "경주시", 35.856076, 129.224989),
        KmaPlace("고령군", KmaPlaceLevel.COUNTY, "경상북도", "고령군", 35.726099, 128.262922),
        KmaPlace("구미시", KmaPlaceLevel.CITY, "경상북도", "구미시", 36.119577, 128.344284),
        KmaPlace("김천시", KmaPlaceLevel.CITY, "경상북도", "김천시", 36.139886, 128.113630),
        KmaPlace("문경시", KmaPlaceLevel.CITY, "경상북도", "문경시", 36.586534, 128.186762),
        KmaPlace("봉화군", KmaPlaceLevel.COUNTY, "경상북도", "봉화군", 36.893100, 128.732569),
        KmaPlace("상주시", KmaPlaceLevel.CITY, "경상북도", "상주시", 36.411014, 128.159040),
        KmaPlace("성주군", KmaPlaceLevel.COUNTY, "경상북도", "성주군", 35.919174, 128.283066),
        KmaPlace("안동시", KmaPlaceLevel.CITY, "경상북도", "안동시", 36.565556, 128.725000),
        KmaPlace("영덕군", KmaPlaceLevel.COUNTY, "경상북도", "영덕군", 36.415023, 129.365265),
        KmaPlace("영양군", KmaPlaceLevel.COUNTY, "경상북도", "영양군", 36.666744, 129.112427),
        KmaPlace("영주시", KmaPlaceLevel.CITY, "경상북도", "영주시", 36.805642, 128.624064),
        KmaPlace("영천시", KmaPlaceLevel.CITY, "경상북도", "영천시", 35.973373, 128.938544),
        KmaPlace("예천군", KmaPlaceLevel.COUNTY, "경상북도", "예천군", 36.646958, 128.437391),
        KmaPlace("울릉군", KmaPlaceLevel.COUNTY, "경상북도", "울릉군", 37.484419, 130.905782),
        KmaPlace("울진군", KmaPlaceLevel.COUNTY, "경상북도", "울진군", 36.993062, 129.400464),
        KmaPlace("의성군", KmaPlaceLevel.COUNTY, "경상북도", "의성군", 36.352717, 128.697176),
        KmaPlace("청도군", KmaPlaceLevel.COUNTY, "경상북도", "청도군", 35.647432, 128.734327),
        KmaPlace("청송군", KmaPlaceLevel.COUNTY, "경상북도", "청송군", 36.436213, 129.057203),
        KmaPlace("칠곡군", KmaPlaceLevel.COUNTY, "경상북도", "칠곡군", 35.995588, 128.401636),
        KmaPlace("포항시", KmaPlaceLevel.CITY, "경상북도", "포항시", 36.018992, 129.343378),
        KmaPlace("남구", KmaPlaceLevel.SUB_DISTRICT, "경상북도", "포항시", 36.008544, 129.359051),
        KmaPlace("북구", KmaPlaceLevel.SUB_DISTRICT, "경상북도", "포항시", 36.043604, 129.368498),
        KmaPlace("경상남도", KmaPlaceLevel.PROVINCE, "경상남도", null, 35.237840, 128.691955),
        KmaPlace("거제시", KmaPlaceLevel.CITY, "경상남도", "거제시", 34.880481, 128.621263),
        KmaPlace("거창군", KmaPlaceLevel.COUNTY, "경상남도", "거창군", 35.686111, 127.910278),
        KmaPlace("고성군", KmaPlaceLevel.COUNTY, "경상남도", "고성군", 34.973047, 128.322324),
        KmaPlace("김해시", KmaPlaceLevel.CITY, "경상남도", "김해시", 35.228567, 128.889317),
        KmaPlace("남해군", KmaPlaceLevel.COUNTY, "경상남도", "남해군", 34.837468, 127.892648),
        KmaPlace("밀양시", KmaPlaceLevel.CITY, "경상남도", "밀양시", 35.503647, 128.746713),
        KmaPlace("사천시", KmaPlaceLevel.CITY, "경상남도", "사천시", 35.003623, 128.064239),
        KmaPlace("산청군", KmaPlaceLevel.COUNTY, "경상남도", "산청군", 35.415563, 127.873420),
        KmaPlace("양산시", KmaPlaceLevel.CITY, "경상남도", "양산시", 35.338611, 129.038611),
        KmaPlace("의령군", KmaPlaceLevel.COUNTY, "경상남도", "의령군", 35.322202, 128.261572),
        KmaPlace("진주시", KmaPlaceLevel.CITY, "경상남도", "진주시", 35.180257, 128.107788),
        KmaPlace("창녕군", KmaPlaceLevel.COUNTY, "경상남도", "창녕군", 35.544578, 128.492148),
        KmaPlace("창원시", KmaPlaceLevel.CITY, "경상남도", "창원시", 35.227858, 128.681815),
        KmaPlace("통영시", KmaPlaceLevel.CITY, "경상남도", "통영시", 34.854093, 128.433259),
        KmaPlace("하동군", KmaPlaceLevel.COUNTY, "경상남도", "하동군", 35.067364, 127.751382),
        KmaPlace("함안군", KmaPlaceLevel.COUNTY, "경상남도", "함안군", 35.272469, 128.406748),
        KmaPlace("함양군", KmaPlaceLevel.COUNTY, "경상남도", "함양군", 35.520541, 127.725184),
        KmaPlace("합천군", KmaPlaceLevel.COUNTY, "경상남도", "합천군", 35.566666, 128.165822),
        KmaPlace("마산합포구", KmaPlaceLevel.SUB_DISTRICT, "경상남도", "창원시", 35.197100, 128.567794),
        KmaPlace("마산회원구", KmaPlaceLevel.SUB_DISTRICT, "경상남도", "창원시", 35.220867, 128.579702),
        KmaPlace("성산구", KmaPlaceLevel.SUB_DISTRICT, "경상남도", "창원시", 35.198396, 128.701584),
        KmaPlace("의창구", KmaPlaceLevel.SUB_DISTRICT, "경상남도", "창원시", 35.253831, 128.640268),
        KmaPlace("진해구", KmaPlaceLevel.SUB_DISTRICT, "경상남도", "창원시", 35.133013, 128.710119),
        KmaPlace("제주특별자치도", KmaPlaceLevel.PROVINCE, "제주특별자치도", null, 33.489046, 126.498032),
        KmaPlace("서귀포시", KmaPlaceLevel.CITY, "제주특별자치도", "서귀포시", 33.249722, 126.560000),
        KmaPlace("제주시", KmaPlaceLevel.CITY, "제주특별자치도", "제주시", 33.499770, 126.531222)
    )

    /**
     * 시·도 이름의 별칭. 옛 이름과 약칭으로도 찾을 수 있게 한다.
     * 전남광주통합특별시는 2026년 통합 전 이름(전라남도·광주광역시)과 약칭(광주특별시)도 받는다.
     */
    private val provinceAliases = mapOf(
        "서울특별시" to listOf("서울", "서울시"),
        "부산광역시" to listOf("부산"),
        "대구광역시" to listOf("대구"),
        "인천광역시" to listOf("인천"),
        "대전광역시" to listOf("대전"),
        "울산광역시" to listOf("울산"),
        "세종특별자치시" to listOf("세종", "세종시"),
        "경기도" to listOf("경기"),
        "강원특별자치도" to listOf("강원", "강원도"),
        "충청북도" to listOf("충북"),
        "충청남도" to listOf("충남"),
        "전북특별자치도" to listOf("전북", "전라북도"),
        "전남광주통합특별시" to listOf("광주", "광주광역시", "광주특별시", "전남", "전라남도", "전남광주", "전남광주특별시"),
        "경상북도" to listOf("경북"),
        "경상남도" to listOf("경남"),
        "제주특별자치도" to listOf("제주", "제주도")
    )

    private val spaceRegex = Regex("\\s+")

    /** 비교용으로 공백을 지우고 소문자로 바꾼다. */
    private fun normalize(text: String): String = text.lowercase().replace(spaceRegex, "")

    /** `태백시` → `태백`, `경기도` → `경기`, `서울특별시` → `서울`처럼 접미사를 떼어 낸다. */
    private fun shortName(name: String): String {
        val suffixes = listOf(
            "특별자치시",
            "특별자치도",
            "특별시",
            "광역시",
            "시",
            "군",
            "구",
            "도"
        )
        suffixes.forEach { suffix ->
            if (name.length > suffix.length && name.endsWith(suffix)) {
                return name.dropLast(suffix.length)
            }
        }
        return name
    }

    private class Entry(
        val place: KmaPlace,
        val name: String,
        val short: String,
        val provinces: List<String>,
        val cities: List<String>,
        val order: Int,
    )

    private val entries: List<Entry> = places.mapIndexed { index, place ->
        Entry(
            place = place,
            name = normalize(place.name),
            short = normalize(shortName(place.name)),
            provinces = (listOf(place.province) + provinceAliases[place.province].orEmpty())
                .map { normalize(it) }
                .distinct(),
            cities = place.city
                ?.let { listOf(it, shortName(it)).map { name -> normalize(name) } }
                .orEmpty(),
            order = index
        )
    }

    val size: Int get() = places.size

    /** 이름이 정확히 같은 항목(테스트·검증용). */
    fun find(province: String, name: String): KmaPlace? {
        return places.firstOrNull { it.province == province && it.name == name }
    }

    /**
     * 한글 검색어로 행정구역을 찾는다. 일치도가 높은 순서로, 같으면 시·도 → 시 → 군 → 구 순서로 준다.
     *
     * 동·도로명까지 붙은 검색어(`서울 강남구 역삼동`)는 목록에 없으므로,
     * 그때는 상세 지명을 뗀 상위 행정구역을 돌려준다.
     */
    fun search(query: String, limit: Int = 20): List<KmaPlace> {
        val exact = searchName(query, limit)
        if (exact.isNotEmpty()) return exact

        val words = query.trim().split(spaceRegex)
        val parents = words.dropLastWhile { isDetailWord(it) }
        return if (parents.isEmpty() || parents.size == words.size) {
            emptyList()
        } else {
            searchName(parents.joinToString(" "), limit)
        }
    }

    /** 동·읍·면·리·도로명과 번지 */
    private fun isDetailWord(word: String): Boolean =
        word.isNotEmpty() && (word.last() in "동읍면리로길가" || word.last().isDigit())

    private fun searchName(query: String, limit: Int): List<KmaPlace> {
        val keyword = normalize(query)
        if (keyword.isEmpty()) return emptyList()

        return entries
            .mapNotNull { entry -> score(entry, keyword)?.let { value -> entry to value } }
            .sortedWith(
                compareByDescending<Pair<Entry, Int>> { it.second }
                    .thenBy { it.first.place.level.ordinal }
                    .thenBy { it.first.order }
            )
            .take(limit)
            .map { it.first.place }
    }

    private fun score(entry: Entry, keyword: String): Int? {
        var best = 0

        fun keep(value: Int) {
            if (value > best) best = value
        }

        if (keyword == entry.name) keep(100)
        if (keyword == entry.short) keep(95)

        // 시·도 이름만 입력한 경우(예: `경기`, `광주`)
        if (entry.place.level == KmaPlaceLevel.PROVINCE && keyword in entry.provinces) keep(98)

        // `광주서구`, `부산해운대`, `경기광주`처럼 시·도 + 이름
        entry.provinces.forEach { province ->
            if (keyword == province + entry.name) keep(97)
            if (keyword == province + entry.short) keep(96)
        }

        // `성남분당`처럼 시 + 일반구 이름
        entry.cities.forEach { city ->
            if (keyword == city + entry.name) keep(94)
            if (keyword == city + entry.short) keep(93)
        }

        // 앞부분이 같은 경우(`해운` → `해운대구`, `춘천` → `춘천시`)
        if (keyword.length >= 2) {
            if (entry.name.startsWith(keyword) || entry.short.startsWith(keyword)) {
                keep(80 - minOf(10, entry.name.length - keyword.length))
            }
            if (entry.name.contains(keyword) || entry.short.contains(keyword)) keep(60)
        }

        // 시·도 이름의 앞부분(`경` → `경기도`는 너무 짧으므로 2글자부터)
        if (entry.place.level == KmaPlaceLevel.PROVINCE && keyword.length >= 2 &&
            entry.provinces.any { it.startsWith(keyword) }
        ) {
            keep(70)
        }

        return if (best == 0) null else best
    }
}
