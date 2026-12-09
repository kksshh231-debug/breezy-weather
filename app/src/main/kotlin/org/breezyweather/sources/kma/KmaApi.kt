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

import io.reactivex.rxjava3.core.Observable
import org.breezyweather.sources.kma.json.AirQualityResponse
import org.breezyweather.sources.kma.json.AirStationResponse
import org.breezyweather.sources.kma.json.KmaForecastResponse
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * 공공데이터포털(apis.data.go.kr) API.
 *
 * serviceKey는 URL 인코딩된 값이든 아니든 동작해야 하므로,
 * 호출 전에 [KmaService]에서 디코딩된 원본 키로 정규화해 넘긴다.
 *
 * Retrofit 인터페이스이므로 기본 인자값 없이 모든 파라미터를 명시적으로 넘긴다.
 */
interface KmaApi {

    // 기상청_단기예보 조회서비스

    @GET("1360000/VilageFcstInfoService_2.0/getUltraSrtNcst")
    fun getUltraSrtNcst(
        @Query("serviceKey") serviceKey: String,
        @Query("pageNo") pageNo: Int,
        @Query("numOfRows") numOfRows: Int,
        @Query("dataType") dataType: String,
        @Query("base_date") baseDate: String,
        @Query("base_time") baseTime: String,
        @Query("nx") nx: Int,
        @Query("ny") ny: Int,
    ): Observable<KmaForecastResponse>

    @GET("1360000/VilageFcstInfoService_2.0/getUltraSrtFcst")
    fun getUltraSrtFcst(
        @Query("serviceKey") serviceKey: String,
        @Query("pageNo") pageNo: Int,
        @Query("numOfRows") numOfRows: Int,
        @Query("dataType") dataType: String,
        @Query("base_date") baseDate: String,
        @Query("base_time") baseTime: String,
        @Query("nx") nx: Int,
        @Query("ny") ny: Int,
    ): Observable<KmaForecastResponse>

    @GET("1360000/VilageFcstInfoService_2.0/getVilageFcst")
    fun getVilageFcst(
        @Query("serviceKey") serviceKey: String,
        @Query("pageNo") pageNo: Int,
        @Query("numOfRows") numOfRows: Int,
        @Query("dataType") dataType: String,
        @Query("base_date") baseDate: String,
        @Query("base_time") baseTime: String,
        @Query("nx") nx: Int,
        @Query("ny") ny: Int,
    ): Observable<KmaForecastResponse>

    // 한국환경공단_에어코리아_대기오염정보

    /** 시·도별 실시간 측정정보 (측정소 이름 목록을 함께 준다) */
    @GET("B552584/ArpltnInforInqireSvc/getCtprvnRltmMesureDnsty")
    fun getCityAirQuality(
        @Query("serviceKey") serviceKey: String,
        @Query("returnType") returnType: String,
        @Query("numOfRows") numOfRows: Int,
        @Query("pageNo") pageNo: Int,
        @Query("sidoName") sidoName: String,
        @Query("ver") ver: String,
    ): Observable<AirQualityResponse>

    /** 측정소별 실시간 측정정보 */
    @GET("B552584/ArpltnInforInqireSvc/getMsrstnAcctoRltmMesureDnsty")
    fun getStationAirQuality(
        @Query("serviceKey") serviceKey: String,
        @Query("returnType") returnType: String,
        @Query("numOfRows") numOfRows: Int,
        @Query("pageNo") pageNo: Int,
        @Query("stationName") stationName: String,
        @Query("dataTerm") dataTerm: String,
        @Query("ver") ver: String,
    ): Observable<AirQualityResponse>

    // 한국환경공단_에어코리아_측정소정보 (선택)

    @GET("B552584/MsrstnInfoInqireSvc/getMsrstnList")
    fun getStationList(
        @Query("serviceKey") serviceKey: String,
        @Query("returnType") returnType: String,
        @Query("numOfRows") numOfRows: Int,
        @Query("pageNo") pageNo: Int,
        @Query("addr") addr: String,
    ): Observable<AirStationResponse>
}
