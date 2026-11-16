package com.greglocaltime.glt.wear

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.rememberAmbientModeManager
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.TimeText
import com.greglocaltime.glt.wear.theme.GltWearTheme

class WearActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // One AmbientModeManager for the whole app, at the top (skill guidance).
            CompositionLocalProvider(LocalAmbientModeManager provides rememberAmbientModeManager()) {
                GltWearTheme {
                    val viewModel: WearViewModel = viewModel(factory = WearViewModel.Factory)
                    val ui by viewModel.uiState.collectAsStateWithLifecycle()

                    val permission = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission(),
                        viewModel::onPermissionResult,
                    )
                    // Like the phone: look up the location once per launch.
                    LaunchedEffect(Unit) {
                        if (viewModel.hasLocationPermission()) {
                            viewModel.refreshLocation()
                        } else {
                            permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                    }

                    // The usual curved device clock at the top; GLT is the big one.
                    AppScaffold(timeText = { TimeText() }) {
                        WearClockScreen(ui)
                    }
                }
            }
        }
    }
}
