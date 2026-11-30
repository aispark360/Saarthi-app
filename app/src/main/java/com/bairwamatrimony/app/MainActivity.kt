package com.bairwamatrimony.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.bairwamatrimony.app.ui.AppRoot
import com.bairwamatrimony.app.ui.theme.MatrimonyTheme

// AppCompatActivity (not ComponentActivity) so the in-app language switch works on Android < 13.
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MatrimonyTheme {
                Surface(Modifier.fillMaxSize()) { AppRoot() }
            }
        }
    }
}
