package io.github.avithegod.laptopmonitor

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import io.github.avithegod.laptopmonitor.ui.AppRoot
import io.github.avithegod.laptopmonitor.ui.MonitorViewModel

class MainActivity : FragmentActivity() {

    private val viewModel: MonitorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppRoot(viewModel)
        }
    }
}
