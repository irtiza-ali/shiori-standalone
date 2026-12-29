package com.desarrollodroide.pagekeeper

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.desarrollodroide.pagekeeper.extensions.openUrlInBrowser
import com.desarrollodroide.pagekeeper.helpers.ThemeManager
import org.koin.android.ext.android.inject
import org.koin.androidx.compose.koinViewModel
import com.desarrollodroide.pagekeeper.navigation.HomeNavGraph

class MainActivity : ComponentActivity() {

    private val themeManager: ThemeManager by inject()

    @RequiresApi(Build.VERSION_CODES.N)
    @OptIn(ExperimentalFoundationApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Shiori)
        // Draw behind the system bars and let them take their colour from the content underneath.
        // This replaces the old `window.statusBarColor` write in ShioriTheme, which is deprecated
        // and a no-op from Android 15 onwards.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            ComposeSetup(themeManager = themeManager) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                ){
                    HomeNavGraph(
                        feedViewModel = koinViewModel(),
                        onFinish = ::finish,
                        openUrlInBrowser = { openUrlInBrowser(it) },
                    )
                }
            }
        }
    }

}

