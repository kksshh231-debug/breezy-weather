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

package org.breezyweather.ui.main

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.PlayerView
import com.google.android.material.appbar.MaterialToolbar
import org.breezyweather.R
import org.breezyweather.common.activities.BreezyActivity

/** 도로 CCTV(HLS) 실시간 영상 재생 화면. */
class RoadCctvPlayerActivity : BreezyActivity() {
    private lateinit var playerView: PlayerView
    private lateinit var loadingView: View
    private lateinit var errorView: View
    private var player: ExoPlayer? = null
    private val url: String
        get() = intent.getStringExtra(EXTRA_URL).orEmpty()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_road_cctv_player)

        val root = findViewById<View>(R.id.road_cctv_player_root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.updatePadding(left = insets.left, top = insets.top, right = insets.right, bottom = insets.bottom)
            windowInsets
        }
        findViewById<MaterialToolbar>(R.id.road_cctv_toolbar).apply {
            title = intent.getStringExtra(EXTRA_NAME)
            setNavigationOnClickListener { finish() }
        }
        playerView = findViewById(R.id.road_cctv_player)
        loadingView = findViewById(R.id.road_cctv_loading)
        errorView = findViewById(R.id.road_cctv_error)
        findViewById<View>(R.id.road_cctv_open_external).setOnClickListener { openExternally() }
    }

    override fun onStart() {
        super.onStart()
        startPlayback()
    }

    override fun onStop() {
        releasePlayer()
        super.onStop()
    }

    override fun finish() {
        // 뒤로 가기·닫기에서는 화면 전환을 기다리지 않고 바로 해제한다
        releasePlayer()
        super.finish()
    }

    @OptIn(UnstableApi::class)
    private fun startPlayback() {
        releasePlayer()
        errorView.visibility = View.GONE
        loadingView.visibility = View.VISIBLE

        // ITS 영상 주소는 .m3u8로 끝나지 않을 수 있고 HTTP↔HTTPS로 넘겨 주기도 한다
        val dataSourceFactory = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .build()

        player = ExoPlayer.Builder(this).build().also { exoPlayer ->
            exoPlayer.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    loadingView.visibility =
                        if (playbackState == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                }

                override fun onPlayerError(error: PlaybackException) {
                    loadingView.visibility = View.GONE
                    errorView.visibility = View.VISIBLE
                }
            })
            playerView.player = exoPlayer
            exoPlayer.setMediaSource(HlsMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem))
            exoPlayer.playWhenReady = true
            exoPlayer.prepare()
        }
    }

    private fun releasePlayer() {
        player?.let {
            playerView.player = null
            it.release()
        }
        player = null
    }

    private fun openExternally() {
        val video = Intent(Intent.ACTION_VIEW).setDataAndType(url.toUri(), MimeTypes.APPLICATION_M3U8)
        val browser = Intent(Intent.ACTION_VIEW, url.toUri())
        try {
            startActivity(video)
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(browser)
            } catch (ignored: ActivityNotFoundException) {
                // 열 수 있는 앱이 없으면 오류 화면을 그대로 둔다
            }
        }
    }

    companion object {
        private const val EXTRA_NAME = "name"
        private const val EXTRA_URL = "url"

        fun newIntent(context: Context, name: String, url: String): Intent =
            Intent(context, RoadCctvPlayerActivity::class.java)
                .putExtra(EXTRA_NAME, name)
                .putExtra(EXTRA_URL, url)
    }
}
