package com.jullynbr.iptv.ui

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.jullynbr.iptv.data.parser.IptvChannel
import com.jullynbr.iptv.data.parser.M3uStreamParser
import com.jullynbr.iptv.data.parser.XtreamCodesHelper
import com.jullynbr.iptv.databinding.ActivityMainBinding
import com.jullynbr.iptv.network.QrCodeTransferServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var qrServer: QrCodeTransferServer
    private var channels: List<IptvChannel> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.rvChannels.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)

        setupQrServer()
        showSetupOverlay()
    }

    private fun setupQrServer() {
        val ip = QrCodeTransferServer.getLocalIpAddress(this)
        val portalUrl = "http://$ip:8765"
        binding.tvQrHint.text = "Escaneie ou acesse no celular:\n$portalUrl"
        binding.ivQrCode.setImageBitmap(QrCodeTransferServer.generateQrBitmap(portalUrl))

        qrServer = QrCodeTransferServer(8765) { m3uUrl, host, user, pass ->
            runOnUiThread {
                hideSetupOverlay()
                when {
                    !m3uUrl.isNullOrBlank() -> loadM3uFromUrl(m3uUrl.trim())
                    !host.isNullOrBlank() && !user.isNullOrBlank() && !pass.isNullOrBlank() -> {
                        loadXtream(host.trim(), user.trim(), pass.trim())
                    }
                    else -> Toast.makeText(this, "Dados inválidos", Toast.LENGTH_SHORT).show()
                }
            }
        }
        qrServer.start(lifecycleScope)
    }

    private fun loadM3uFromUrl(url: String) {
        lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15_000
                        readTimeout = 25_000
                    }
                    conn.inputStream.use { M3uStreamParser.parse(it) }
                }
                onChannelsLoaded(parsed)
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Erro M3U: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                binding.progressBar.visibility = View.GONE
            }
        }
    }

    private fun loadXtream(host: String, user: String, pass: String) {
        lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            try {
                val parsed = XtreamCodesHelper.downloadAndParseXtream(host, user, pass)
                onChannelsLoaded(parsed)
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Erro Xtream: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                binding.progressBar.visibility = View.GONE
            }
        }
    }

    private fun onChannelsLoaded(list: List<IptvChannel>) {
        channels = list
        binding.tvChannelCount.text = "${list.size} canais carregados"
        binding.rvChannels.requestFocus()
    }

    fun openChannel(channel: IptvChannel) {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_STREAM_URL, channel.streamUrl)
            putExtra(PlayerActivity.EXTRA_CHANNEL_TITLE, channel.title)
            putExtra(PlayerActivity.EXTRA_USER_AGENT, channel.userAgent ?: "")
        }
        startActivity(intent)
    }

    private fun showSetupOverlay() {
        binding.qrSetupContainer.visibility = View.VISIBLE
    }

    private fun hideSetupOverlay() {
        binding.qrSetupContainer.visibility = View.GONE
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_INFO) {
            if (binding.qrSetupContainer.visibility == View.VISIBLE) hideSetupOverlay() else showSetupOverlay()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        qrServer.stop()
        super.onDestroy()
    }
}
