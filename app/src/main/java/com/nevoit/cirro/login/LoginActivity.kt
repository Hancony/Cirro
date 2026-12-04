package com.nevoit.cirro.login

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.nevoit.cirro.ui.CirroTheme
import com.nevoit.material.core.component.Surface

class LoginActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CirroTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    QrLoginScreen(
                        onClose = { finish() },
                        onLoginConfirmed = {
                            setResult(Activity.RESULT_OK)
                            finish()
                        },
                    )
                }
            }
        }
    }
}
