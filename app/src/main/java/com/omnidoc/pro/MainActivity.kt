package com.omnidoc.pro

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.omnidoc.pro.ui.navigation.AppNavHost
import com.omnidoc.pro.ui.theme.Background
import com.omnidoc.pro.ui.theme.OmniDocTheme
import dagger.hilt.android.AndroidEntryPoint
import androidx.compose.foundation.layout.Box

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Handle incoming file intent
        val initialUri: String? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data?.toString()
            else -> null
        }

        setContent {
            OmniDocTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Background)
                ) {
                    AppNavHost(initialUri = initialUri)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}
