package com.jullynbr.iptv.ui

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.jullynbr.iptv.databinding.ActivityPlayerBinding
import com.jullynbr.iptv.player.ExoPlayerFactory

class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val streamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty()
        val channelTitle = intent.getStringExtra(EXTRA_CHANNEL_TITLE).orEmpty()
        val customUa = intent.getStringExtra(EXTRA_USER_AGENT).orEmpty()

        binding.tvChannelTitle.text = channelTitle

        if (streamUrl.isBlank()) {
            Toast.makeText(this, "URL de stream inválida", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val headers = mutableMapOf<String, String>()
        val exo = ExoPlayerFactory.createOptimizedPlayer(
            context = this,
            userAgent = if (customUa.isNotBlank()) customUa else "jullynbr-tv/1.0 (Linux; AndroidTV) Media3",
            customHeaders = headers,
            onReconnecting = { attempt ->
                runOnUiThread {
                    binding.tvStatusOverlay.visibility = View.VISIBLE
                    binding.tvStatusOverlay.text = "Reconectando... ($attempt/5)"
                }
            },
            onFatalError = { msg ->
                runOnUiThread {
                    binding.tvStatusOverlay.visibility = View.VISIBLE
                    binding.tvStatusOverlay.text = msg
                }
            }
        )

        player = exo
        binding.playerView.player = exo

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        binding.progressBuffering.visibility = View.VISIBLE
                    }
                    Player.STATE_READY -> {
                        binding.progressBuffering.visibility = View.GONE
                        binding.tvStatusOverlay.visibility = View.GONE
                    }
                }
            }
        })

        exo.setMediaItem(ExoPlayerFactory.buildMediaItem(streamUrl))
        exo.prepare()
        exo.playWhenReady = true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                player?.let { if (it.isPlaying) it.pause() else it.play() }
                return true
            }
            KeyEvent.KEYCODE_BACK -> {
                finish()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        binding.playerView.player = null
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_STREAM_URL = "extra_stream_url"
        const val EXTRA_CHANNEL_TITLE = "extra_channel_title"
        const val EXTRA_USER_AGENT = "extra_user_agent"
    }
}
