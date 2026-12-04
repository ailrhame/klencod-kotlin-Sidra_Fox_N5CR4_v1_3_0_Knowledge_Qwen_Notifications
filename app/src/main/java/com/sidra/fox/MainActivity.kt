package com.sidra.fox

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import com.sidra.fox.ui.SidraApp
import com.sidra.fox.ui.SidraViewModel
import com.sidra.fox.data.AbsenceCheckInScheduler
import com.sidra.fox.ui.theme.SidraTheme

class MainActivity : ComponentActivity() {
    private val viewModel: SidraViewModel by viewModels()

    override fun onStart() {
        super.onStart()
        AbsenceCheckInScheduler.markAppForeground(this)
    }

    override fun onStop() {
        AbsenceCheckInScheduler.markAppBackground(this)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        viewModel.rescheduleReminders()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            SidraTheme(themeName = state.settings.theme) {
                SidraApp(viewModel)
            }
        }
    }
}