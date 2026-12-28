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

package org.breezyweather.ui.main.adapters.main.holder

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import breezyweather.domain.location.model.Location
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.breezyweather.R
import org.breezyweather.common.activities.BreezyActivity
import org.breezyweather.common.utils.helpers.SnackbarHelper
import org.breezyweather.domain.settings.SourceConfigStore
import org.breezyweather.sources.kma.CctvResult
import org.breezyweather.sources.kma.KmaService
import org.breezyweather.sources.kma.RoadCctv
import org.breezyweather.sources.kma.RoadCctvState
import org.breezyweather.sources.kma.RoadCctvStore
import org.breezyweather.sources.kma.kmaCityCctvUrl
import org.breezyweather.ui.main.RoadCctvPlayerActivity
import org.breezyweather.ui.theme.resource.providers.ResourceProvider
import java.util.Locale

class RoadCctvViewHolder(parent: ViewGroup) : AbstractMainCardViewHolder(
    LayoutInflater.from(parent.context).inflate(R.layout.container_main_road_cctv, parent, false)
) {
    private val loadButton: MaterialButton = itemView.findViewById(R.id.road_cctv_load)
    private val progressView: LinearProgressIndicator = itemView.findViewById(R.id.road_cctv_progress)
    private val messageView: TextView = itemView.findViewById(R.id.road_cctv_message)
    private val listView: LinearLayout = itemView.findViewById(R.id.road_cctv_list)
    private val cityMapButton: MaterialButton = itemView.findViewById(R.id.road_cctv_city_map)
    private var collectJob: Job? = null

    override fun onBindView(
        activity: BreezyActivity,
        location: Location,
        provider: ResourceProvider,
        listAnimationEnabled: Boolean,
        itemAnimationEnabled: Boolean,
    ) {
        super.onBindView(activity, location, provider, listAnimationEnabled, itemAnimationEnabled)

        val apiKey = SourceConfigStore(activity, KmaService.SOURCE_ID)
            .getString(KmaService.ITS_API_KEY, null)
            .orEmpty()
        val load = { RoadCctvStore.load(location.latitude, location.longitude, apiKey) }
        loadButton.setOnClickListener { load() }
        cityMapButton.setOnClickListener {
            openInBrowser(activity, kmaCityCctvUrl(location.admin1, location.city))
        }

        collectJob?.cancel()
        collectJob = activity.lifecycleScope.launch {
            RoadCctvStore.state(location.latitude, location.longitude, apiKey).collect { state ->
                render(activity, state, load)
            }
        }
    }

    private fun openInBrowser(activity: BreezyActivity, url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            SnackbarHelper.showSnackbar(activity.getString(R.string.road_cctv_no_browser))
        }
    }

    override fun onRecycleView() {
        super.onRecycleView()
        collectJob?.cancel()
        collectJob = null
    }

    private fun render(activity: BreezyActivity, state: RoadCctvState, reload: () -> Unit) {
        loadButton.isEnabled = !state.isLoading
        loadButton.setText(if (state.result == null) R.string.road_cctv_load else R.string.road_cctv_reload)
        progressView.visibility = if (state.isLoading) View.VISIBLE else View.GONE

        val message = when (state.result) {
            CctvResult.Empty -> R.string.road_cctv_empty
            CctvResult.Unauthorized -> R.string.road_cctv_error_key
            CctvResult.NetworkError -> R.string.road_cctv_error_network
            is CctvResult.ServerError -> R.string.road_cctv_error_server
            is CctvResult.Success, null -> null
        }
        messageView.visibility = if (message != null) View.VISIBLE else View.GONE
        message?.let {
            val detail = (state.result as? CctvResult.ServerError)?.detail
            val text = activity.getString(it)
            messageView.text = if (detail == null) text else "$text\n($detail)"
        }

        listView.removeAllViews()
        (state.result as? CctvResult.Success)?.items?.forEach { cctv ->
            listView.addView(createRow(activity, cctv, state, reload))
        }
    }

    private fun createRow(
        activity: BreezyActivity,
        cctv: RoadCctv,
        state: RoadCctvState,
        reload: () -> Unit,
    ): View {
        val row = LayoutInflater.from(activity).inflate(R.layout.item_road_cctv, listView, false)
        val name = cctv.name.ifEmpty { activity.getString(R.string.road_cctv_unnamed) }
        row.findViewById<TextView>(R.id.road_cctv_name).text = name
        row.findViewById<TextView>(R.id.road_cctv_distance).text =
            String.format(Locale.getDefault(), "%.1fkm", cctv.distanceKm)
        row.setOnClickListener {
            if (state.isStale(System.currentTimeMillis())) {
                SnackbarHelper.showSnackbar(activity.getString(R.string.road_cctv_refreshing))
                reload()
            } else {
                activity.startActivity(RoadCctvPlayerActivity.newIntent(activity, name, cctv.url))
            }
        }
        return row
    }
}
