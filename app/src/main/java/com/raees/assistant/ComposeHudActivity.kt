package com.raees.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Raees Compose HUD screen. Jetpack Compose Canvas se bana hua hai,
 * View system se alag. Is ko LauncherActivity ya MainActivity se
 * khola ja sakta hai. Branding yahan bhi settings se aati hai (Branding.brandText).
 * locked hai, kabhi change nahi hoti.
 */
class ComposeHudActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var state by remember { mutableStateOf(HudState.IDLE) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF050B14))
            ) {
                RaeesParticlesCanvas(modifier = Modifier.fillMaxSize())
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(modifier = Modifier.height(48.dp))
                    Text(
                        text = Branding.brandText(this@ComposeHudActivity),
                        style = TextStyle(
                            color = Color(0xFF00E5FF),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            shadow = Shadow(
                                color = Color(0xFF00E5FF),
                                offset = Offset(0f, 0f),
                                blurRadius = 18f
                            )
                        )
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                    RaeesReactorCanvas(state = state)
                    Spacer(modifier = Modifier.height(24.dp))
                    RaeesWaveformCanvas(
                        state = state,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "State: " + state.name,
                        style = TextStyle(
                            color = Color(0xFF9FB8C8),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    )
                }
            }
        }
    }
}
