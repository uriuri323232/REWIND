package com.rewind.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.rewind.app.ui.RewindApp
import com.rewind.app.ui.RewindViewModel
import com.rewind.app.ui.RewindViewModelFactory

class MainActivity : ComponentActivity() {
    private val vm: RewindViewModel by viewModels {
        RewindViewModelFactory((application as RewindApplication).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { RewindApp(vm) }
    }
}
