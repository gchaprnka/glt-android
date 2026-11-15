package com.greglocaltime.glt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.greglocaltime.glt.ui.GltScreen
import com.greglocaltime.glt.ui.theme.GregLocalTimeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GregLocalTimeTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    GltScreen(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}
