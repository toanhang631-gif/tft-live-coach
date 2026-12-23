package com.tftcoach.live

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.SeekBar
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.tftcoach.live.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var speechRate = 1.20f

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* ignore */ }

    private val mediaProjectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val intent = Intent(this, TftCoachService::class.java).apply {
                    action = TftCoachService.ACTION_START
                    putExtra(TftCoachService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(TftCoachService.EXTRA_RESULT_DATA, result.data)
                    putExtra(TftCoachService.EXTRA_SPEECH_RATE, speechRate)
                }
                ContextCompat.startForegroundService(this, intent)
                binding.txtStatus.text = "Trạng thái: Đang chạy — mở TFT để nghe gọi kèo"
            } else {
                binding.txtStatus.text = "Trạng thái: Bạn đã hủy quyền quay màn hình"
            }
        }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val debugText = intent?.getStringExtra(TftCoachService.EXTRA_DEBUG_TEXT) ?: return
            binding.txtLastState.text = debugText
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        binding.seekSpeechRate.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                speechRate = 0.8f + (progress / 100f) * 1.0f
                binding.txtSpeechRate.text = "%.2fx".format(speechRate)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.btnOverlayPermission.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            } else {
                binding.txtStatus.text = "Trạng thái: Đã có quyền hiển thị nổi"
            }
        }

        binding.btnCalibrate.setOnClickListener {
            startActivity(Intent(this, RoiCalibrationActivity::class.java))
        }

        binding.btnStart.setOnClickListener {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
        }

        binding.btnStop.setOnClickListener {
            startService(
                Intent(this, TftCoachService::class.java).apply {
                    action = TftCoachService.ACTION_STOP
                }
            )
            binding.txtStatus.text = "Trạng thái: Đã dừng"
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(TftCoachService.BROADCAST_STATE_UPDATE)
        ContextCompat.registerReceiver(this, stateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStop() {
        runCatching { unregisterReceiver(stateReceiver) }
        super.onStop()
    }
}
