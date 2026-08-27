package com.vm2st.screenshotmapper.presentation

import android.content.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import android.text.TextUtils
import android.content.BroadcastReceiver
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.vm2st.screenshotmapper.R
import com.vm2st.screenshotmapper.databinding.ActivityMainBinding
import com.vm2st.screenshotmapper.domain.CaptureResult
import com.vm2st.screenshotmapper.service.ScreenAccessibilityService
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private companion object {
        const val PREFS_QUICK_CONTROLS = "quick_controls"
        const val KEY_QUICK_CONTROLS_ENABLED = "enabled"
        const val ACTION_QUICK_CONTROLS_CHANGED = "com.vm2st.screenshotmapper.QUICK_CONTROLS_CHANGED"
        const val EXTRA_ENABLED = "enabled"
    }
    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()
    private var latestUri: Uri? = null
    private var receiverRegistered = false
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val captureReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val uri = intent?.getStringExtra(ScreenAccessibilityService.EXTRA_CAPTURE_URI)?.let(Uri::parse) ?: return
            latestUri = uri
            binding.previewImage.setImageURI(uri)
            viewModel.addExternalRecent(uri)
            toast(R.string.capture_saved)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.accessibilityButton.setOnClickListener { openAccessibilitySettings() }
        binding.shareButton.setOnClickListener { latestUri?.let(::share) ?: toast(R.string.no_wireframe_yet) }
        binding.notificationButton.setOnClickListener { requestNotificationPermissionIfNeeded(); toast(R.string.notification_hint) }
        setupQuickControlsSwitch()
        observe()
    }

    override fun onResume() {
        super.onResume()
        updateAccessibilityStatus()
        registerReceiverCompat()
    }

    override fun onPause() {
        if (receiverRegistered) {
            runCatching { unregisterReceiver(captureReceiver) }
            receiverRegistered = false
        }
        super.onPause()
    }

    private fun registerReceiverCompat() {
        if (receiverRegistered) return
        val filter = IntentFilter(ScreenAccessibilityService.ACTION_CAPTURE_SAVED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(captureReceiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(captureReceiver, filter)
        receiverRegistered = true
    }


    private fun setupQuickControlsSwitch() {
        val prefs = getSharedPreferences(PREFS_QUICK_CONTROLS, MODE_PRIVATE)
        binding.quickControlsSwitch.isChecked = prefs.getBoolean(KEY_QUICK_CONTROLS_ENABLED, true)
        binding.quickControlsSwitch.setOnCheckedChangeListener { _, enabled ->
            prefs.edit().putBoolean(KEY_QUICK_CONTROLS_ENABLED, enabled).apply()
            val intent = Intent(ACTION_QUICK_CONTROLS_CHANGED)
                .setPackage(packageName)
                .putExtra(EXTRA_ENABLED, enabled)
            sendBroadcast(intent)
            toast(if (enabled) R.string.quick_controls_on else R.string.quick_controls_off)
        }
    }

    private fun observe() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.captureResult.collect(::renderResult) }
                launch { viewModel.recent.collect(::renderRecent) }
            }
        }
    }

    private fun renderResult(result: CaptureResult?) {
        when (result) {
            null -> Unit
            CaptureResult.ServiceUnavailable -> toast(R.string.enable_accessibility_first)
            CaptureResult.EmptyTree -> toast(R.string.empty_tree)
            is CaptureResult.Error -> toast(R.string.capture_failed)
            is CaptureResult.Success -> {
                latestUri = result.uri
                binding.previewImage.setImageURI(result.uri)
                toast(getString(R.string.capture_complete, result.nodes))
            }
        }
    }

    private fun renderRecent(items: List<Uri>) {
        binding.recentContainer.removeAllViews()
        items.forEachIndexed { index, uri ->
            val v = TextView(this).apply {
                text = getString(R.string.recent_item, index + 1, uri.lastPathSegment ?: uri.toString())
                setPadding(0, 12, 0, 12)
                setOnClickListener { latestUri = uri; binding.previewImage.setImageURI(uri) }
            }
            binding.recentContainer.addView(v)
        }
    }

    private fun updateAccessibilityStatus() {
        val enabled = isAccessibilityEnabled()
        binding.statusText.text = getString(if (enabled) R.string.accessibility_enabled else R.string.accessibility_disabled)
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = "$packageName/${packageName}.service.ScreenAccessibilityService"
        val expectedShort = "$packageName/.service.ScreenAccessibilityService"
        val setting = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return setting.split(':').any { TextUtils.equals(it, expected) || TextUtils.equals(it, expectedShort) }
    }

    private fun openAccessibilitySettings() = startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun share(uri: Uri) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share_latest)))
    }

    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_SHORT).show()
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
