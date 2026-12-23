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
import android.widget.Toast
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
                saveConfig()
                val intent = Intent(this, TftCoachService::class.java).apply {
                    action = TftCoachService.ACTION_START
                    putExtra(TftCoachService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(TftCoachService.EXTRA_RESULT_DATA, result.data)
                }
                ContextCompat.startForegroundService(this, intent)
                binding.txtStatus.text = "Trạng thái: Đang chạy — mở TFT, bấm nút SOI bất cứ lúc nào"
            } else {
                binding.txtStatus.text = "Trạng thái: Bạn đã hủy quyền quay màn hình"
            }
        }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent?.getStringExtra(TftCoachService.EXTRA_DEBUG_TEXT)?.let {
                binding.txtLastState.text = it
            }
            intent?.getStringExtra(TftCoachService.EXTRA_ADVICE_TEXT)?.let {
                binding.txtLastAdvice.text = it
            }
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

        // Load saved config
        binding.edtApiKey.setText(CoachPrefs.getApiKey(this))
        binding.edtModel.setText(CoachPrefs.getModel(this))
        binding.switchAutoStage.isChecked = CoachPrefs.isAutoStageEnabled(this)
        speechRate = CoachPrefs.getSpeechRate(this)
        binding.seekSpeechRate.progress = (((speechRate - 0.8f) / 1.0f) * 100f).toInt().coerceIn(0, 100)
        binding.txtSpeechRate.text = "%.2fx".format(speechRate)

        binding.seekSpeechRate.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                speechRate = 0.8f + (progress / 100f) * 1.0f
                binding.txtSpeechRate.text = "%.2fx".format(speechRate)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.btnSaveConfig.setOnClickListener {
            saveConfig()
            Toast.makeText(this, "Đã lưu cấu hình AI", Toast.LENGTH_SHORT).show()
        }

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
            saveConfig()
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

    private fun saveConfig() {
        CoachPrefs.save(
            context = this,
            apiKey = binding.edtApiKey.text?.toString().orEmpty(),
            model = binding.edtModel.text?.toString().orEmpty(),
            autoStage = binding.switchAutoStage.isChecked,
            speechRate = speechRate
        )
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
