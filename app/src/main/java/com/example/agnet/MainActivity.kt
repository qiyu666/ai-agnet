package com.example.agnet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.agnet.ui.AgnetRoot
import com.example.agnet.ui.AgnetTheme
import com.example.agnet.viewmodel.AgentViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AgnetTheme {
                val vm: AgentViewModel = viewModel()
                AgnetRoot(vm)
            }
        }
    }
}
