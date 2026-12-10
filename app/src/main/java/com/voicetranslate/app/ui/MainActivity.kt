package com.voicetranslate.app.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.voicetranslate.app.core.AudioSourceMode
import com.voicetranslate.app.overlay.TranslationOverlayService

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val autoBenchmarkTrigger = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#0D1117")),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#151B24"))
        )
        if (intent?.getBooleanExtra(EXTRA_RUN_BENCHMARK, false) == true) {
            autoBenchmarkTrigger.intValue++
        }
        setContent {
            VoiceTranslateTheme {
                MainAppShell(
                    viewModel = viewModel,
                    benchmarkTriggerCount = autoBenchmarkTrigger.intValue,
                    onRequestStartOverlay = ::beginStartOverlayFlow,
                    onRequestStopOverlay = ::stopOverlayService
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_RUN_BENCHMARK, false)) {
            autoBenchmarkTrigger.intValue++
        }
    }

    private fun beginStartOverlayFlow(
        audioSource: AudioSourceMode,
        launchMicPermission: (Array<String>) -> Unit,
        launchOverlaySettings: () -> Unit,
        launchMediaProjection: (Intent) -> Unit
    ) {
        val neededPermissions = buildList {
            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (neededPermissions.isNotEmpty()) {
            launchMicPermission(neededPermissions.toTypedArray())
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "Grant 'Display over other apps' permission, then tap Start again.",
                Toast.LENGTH_LONG
            ).show()
            launchOverlaySettings()
            return
        }

        if (audioSource == AudioSourceMode.INTERNAL_AUDIO) {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            launchMediaProjection(mpm.createScreenCaptureIntent())
        } else {
            startOverlayService(Activity.RESULT_CANCELED, null)
        }
    }

    private fun startOverlayService(resultCode: Int, data: Intent?) {
        val intent = TranslationOverlayService.createStartIntent(this, resultCode, data)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopOverlayService() {
        startService(TranslationOverlayService.createStopIntent(this))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun MainAppShell(
        viewModel: MainViewModel,
        benchmarkTriggerCount: Int,
        onRequestStartOverlay: (
            AudioSourceMode,
            (Array<String>) -> Unit,
            () -> Unit,
            (Intent) -> Unit
        ) -> Unit,
        onRequestStopOverlay: () -> Unit
    ) {
        val settings by viewModel.settings.collectAsState()
        val pipelineState by viewModel.pipelineState.collectAsState()
        val modelStates by viewModel.modelStates.collectAsState()
        val transcripts by viewModel.transcripts.collectAsState()
        val apiLogs by viewModel.apiLogs.collectAsState()
        val benchmarkState by viewModel.benchmarkState.collectAsState()
        val runtimeSnapshot by viewModel.runtimeSnapshot.collectAsState()

        var selectedTab by remember { mutableIntStateOf(0) }

        LaunchedEffect(benchmarkTriggerCount) {
            if (benchmarkTriggerCount > 0) {
                selectedTab = 3
                viewModel.runBenchmark()
            }
        }

        val projectionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                startOverlayService(result.resultCode, result.data)
            } else {
                Toast.makeText(
                    this,
                    "Internal audio capture cancelled. Switch to Mic or try again.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val overlayPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult()
        ) { /* User returns from system settings */ }

        val permissionsLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions()
        ) { _ ->
            val audioGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (audioGranted) {
                onRequestStartOverlay(
                    settings.audioSource,
                    { },
                    {
                        overlayPermissionLauncher.launch(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    },
                    { projectionLauncher.launch(it) }
                )
            } else {
                Toast.makeText(
                    this,
                    "Audio permission is required for voice translation.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        Scaffold(
            containerColor = StudioTokens.BgCanvas,
            topBar = {
                TopAppBar(
                    title = { Text("VoiceTranslate Overlay") },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = StudioTokens.BgCanvas,
                        titleContentColor = StudioTokens.TextPrimary
                    )
                )
            },
            bottomBar = {
                NavigationBar(containerColor = StudioTokens.BgSurface) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Tune, contentDescription = "Control") },
                        label = { Text("Control") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.CloudDownload, contentDescription = "Models") },
                        label = { Text("Models") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.History, contentDescription = "History") },
                        label = { Text("History") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Icon(Icons.Default.Science, contentDescription = "Test Lab") },
                        label = { Text("Test Lab") }
                    )
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                when (selectedTab) {
                    0 -> ControlScreen(
                        settings = settings,
                        pipelineState = pipelineState,
                        runtimeSnapshot = runtimeSnapshot,
                        modelStates = modelStates,
                        onStartOverlay = {
                            onRequestStartOverlay(
                                settings.audioSource,
                                { perms -> permissionsLauncher.launch(perms) },
                                {
                                    overlayPermissionLauncher.launch(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:$packageName")
                                        )
                                    )
                                },
                                { captureIntent -> projectionLauncher.launch(captureIntent) }
                            )
                        },
                        onStopOverlay = onRequestStopOverlay,
                        onOpenModelsTab = { selectedTab = 1 },
                        viewModel = viewModel
                    )

                    1 -> ModelsScreen(
                        modelStates = modelStates,
                        viewModel = viewModel
                    )

                    2 -> HistoryScreen(
                        transcripts = transcripts,
                        apiLogs = apiLogs,
                        viewModel = viewModel
                    )

                    3 -> TestLabScreen(
                        benchmarkState = benchmarkState,
                        clips = viewModel.benchmarkClips,
                        onRunBenchmark = viewModel::runBenchmark
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_RUN_BENCHMARK = "run_benchmark"
    }
}
