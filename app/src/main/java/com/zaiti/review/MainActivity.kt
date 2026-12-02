package com.zaiti.review

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zaiti.review.ui.ZaitiScreen
import com.zaiti.review.ui.ZaitiViewModel
import com.zaiti.review.ui.theme.ZaitiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ZaitiTheme {
                val vm: ZaitiViewModel = viewModel()
                ZaitiScreen(viewModel = vm)
            }
        }
    }
}
