package com.jchuang1977.ceramichex

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.lifecycle.ViewModelProvider
import com.jchuang1977.ceramichex.ui.CeramicApp

class MainActivity : ComponentActivity() {
    private lateinit var model: CeramicViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        model = ViewModelProvider(this)[CeramicViewModel::class.java]
        setContent { CeramicApp(model) }
    }

    override fun onPause() {
        model.pause()
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        model.leaderboard.foreground(true)
    }

    override fun onStop() {
        model.leaderboard.foreground(false)
        super.onStop()
    }
}
