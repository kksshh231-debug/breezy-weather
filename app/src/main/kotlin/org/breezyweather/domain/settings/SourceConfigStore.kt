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

package org.breezyweather.domain.settings

import android.content.Context

class SourceConfigStore(
    context: Context,
    sourceId: String,
) : ConfigStore(context, preferencesName(sourceId)) {

    companion object {

        /**
         * 소스 설정이 저장되는 SharedPreferences 이름. 저장소를 직접 열어
         * 변경을 지켜보는 화면(RootSettingsScreen)과 이름이 어긋나지 않게 한 곳에서 만든다.
         */
        fun preferencesName(sourceId: String) = "source_" + sourceId + "_preferences"
    }
}
