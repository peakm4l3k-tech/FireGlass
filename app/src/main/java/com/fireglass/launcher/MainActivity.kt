package com.fireglass.launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    private val tick = mutableLongStateOf(System.currentTimeMillis())
    private val apps = mutableStateOf<List<AppEntry>>(emptyList())
    private val recents = mutableStateOf<List<String>>(emptyList())

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var repo: AppRepository
    private lateinit var prefs: SharedPreferences
    private var receiversOn = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REMOVED,
                Intent.ACTION_PACKAGE_REPLACED -> reloadApps()
                else -> tick.longValue = System.currentTimeMillis()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = AppRepository(applicationContext)
        prefs = getSharedPreferences("fireglass", MODE_PRIVATE)
        recents.value = prefs.getString("recents", "")
            .orEmpty().split(",").filter { it.isNotBlank() }

        // A launcher must never exit on Back.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { /* stay home */ }
        })

        setContent {
            HomeScreen(
                apps = apps.value,
                recents = recents.value,
                now = tick.longValue,
                onLaunch = ::launchApp,
                onInfo = ::openAppInfo
            )
        }
    }

    // Receivers only live while the launcher is visible: zero background work otherwise.
    override fun onStart() {
        super.onStart()
        val time = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        val pkgs = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiver(receiver, time)
        registerReceiver(receiver, pkgs)
        receiversOn = true
        tick.longValue = System.currentTimeMillis()
        reloadApps()
    }

    override fun onStop() {
        if (receiversOn) {
            unregisterReceiver(receiver)
            receiversOn = false
        }
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) IconCache.clear()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun reloadApps() {
        io.execute {
            val list = runCatching { repo.load() }.getOrNull() ?: return@execute
            runOnUiThread { if (list != apps.value) apps.value = list }
        }
    }

    private fun launchApp(e: AppEntry) {
        val category = if (e.tv) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(category)
            .setComponent(e.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(intent)
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            pushRecent(e.pkg)
        } catch (_: Exception) {
            Toast.makeText(this, "Can't open ${e.label}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAppInfo(e: AppEntry) {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${e.pkg}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            Toast.makeText(this, "App info not available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pushRecent(pkg: String) {
        val list = (listOf(pkg) + recents.value.filter { it != pkg }).take(8)
        recents.value = list
        prefs.edit().putString("recents", list.joinToString(",")).apply()
    }
}
