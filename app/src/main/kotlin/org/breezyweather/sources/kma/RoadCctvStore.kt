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

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RoadCctvState(
    val isLoading: Boolean = false,
    val result: CctvResult? = null,
    val loadedAtMillis: Long = 0L,
) {
    /** ITS 영상 주소는 시간이 지나면 만료되므로 오래된 목록은 다시 받는다. */
    fun isStale(nowMillis: Long): Boolean = nowMillis - loadedAtMillis > STALE_AFTER_MILLIS

    companion object {
        private const val STALE_AFTER_MILLIS = 5 * 60 * 1000L
    }
}

/**
 * 카드가 재활용되거나 화면이 다시 그려져도 불러온 목록이 남도록 메모리에만 보관한다.
 * 사용자가 버튼을 눌렀을 때만 [load]가 호출된다.
 */
object RoadCctvStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val repository = ItsCctvRepository()
    private val states = mutableMapOf<String, MutableStateFlow<RoadCctvState>>()

    private fun key(latitude: Double, longitude: Double, apiKey: String) =
        "$latitude,$longitude,${effectiveItsApiKey(apiKey).hashCode()}"

    private fun flowFor(latitude: Double, longitude: Double, apiKey: String) =
        states.getOrPut(key(latitude, longitude, apiKey)) { MutableStateFlow(RoadCctvState()) }

    fun state(latitude: Double, longitude: Double, apiKey: String): StateFlow<RoadCctvState> =
        flowFor(latitude, longitude, apiKey).asStateFlow()

    fun load(latitude: Double, longitude: Double, apiKey: String) {
        val flow = flowFor(latitude, longitude, apiKey)
        if (flow.value.isLoading) return
        flow.value = flow.value.copy(isLoading = true)
        scope.launch {
            val result = repository.findNearby(latitude, longitude, apiKey)
            flow.value = RoadCctvState(result = result, loadedAtMillis = System.currentTimeMillis())
        }
    }
}
