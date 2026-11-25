package openshelf

import android.os.Bundle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val motionEnabled = systemAnimationsEnabled(this)
        setContent {
            var showWordmark by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                delay(450)
                showWordmark = false
            }
            AnimatedContent(
                targetState = showWordmark,
                transitionSpec = {
                    if (motionEnabled) {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                    } else {
                        EnterTransition.None togetherWith ExitTransition.None
                    }
                },
                label = "startup transition"
            ) { showStartupWordmark ->
                if (showStartupWordmark) {
                    Box(
                        Modifier.fillMaxSize().background(Color(0xFFF5F5F0)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "OpenShelf",
                            color = Color(0xFF146B57),
                            fontSize = 36.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    OpenShelfApp()
                }
            }
        }
    }
}
