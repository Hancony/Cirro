package com.nevoit.cirro

import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.nevoit.cirro.data.SongLikeRepository
import com.nevoit.cirro.ui.CirroTheme
import com.nevoit.material.core.utility.clearBackground
import com.nevoit.material.navigation.shape.DeviceCornerState
import com.nevoit.material.navigation.shape.LocalDeviceCorners
import com.nevoit.material.theme.local.LocalContentColor
import com.nevoit.sfcompose.symbols.LocalSFSymbolColor
import org.koin.android.ext.android.get

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        get<SongLikeRepository>().onForeground()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val corners = DeviceCornerState()

        setContent {

            CirroTheme {
                CompositionLocalProvider(
                    LocalDeviceCorners provides corners,
                    LocalSFSymbolColor provides LocalContentColor.current
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Main()
                    }
                }
            }
        }

        val content = findViewById<View>(android.R.id.content)

        content.setOnApplyWindowInsetsListener { view, insets ->
            corners.update(view.rootWindowInsets ?: insets)
            view.onApplyWindowInsets(insets)
        }

        content.rootWindowInsets?.let(corners::update)
        content.requestApplyInsets()

        clearBackground()
    }
}
