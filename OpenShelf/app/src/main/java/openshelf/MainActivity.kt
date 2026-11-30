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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val authPrefs by lazy { getSharedPreferences("access", MODE_PRIVATE) }
    private var locked by mutableStateOf(false)
    var lockEnabled by mutableStateOf(false)
        private set
    private var changing = false
    private var prompting = false
    private val credential = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) {
        prompting = false
        if (it.resultCode == RESULT_OK) {
            if (changing) {
                lockEnabled = !lockEnabled
                protectRecents()
                authPrefs.edit().putBoolean("enabled",lockEnabled).apply()
            }
            locked = false
        }
        changing = false
    }
    private fun protectRecents() {
        val flag = android.view.WindowManager.LayoutParams.FLAG_SECURE
        if (lockEnabled) window.addFlags(flag) else window.clearFlags(flag)
    }
    fun authenticate(change: Boolean) {
        if (prompting) return
        val manager = getSystemService(android.app.KeyguardManager::class.java)
        val challenge = manager?.createConfirmDeviceCredentialIntent("OpenShelf","Confirm your device credential")
        if (challenge == null) {
            android.widget.Toast.makeText(this,"Set up an Android screen lock in Settings first.",android.widget.Toast.LENGTH_LONG).show()
            return
        }
        changing = change
        prompting = true
        credential.launch(challenge)
    }
    override fun onStop() {
        super.onStop()
        if (lockEnabled && !prompting) locked = true
    }
    private var incoming by mutableStateOf<String?>(null)
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming = intent.dataString ?: intent.getCharSequenceExtra(android.content.Intent.EXTRA_TEXT)?.toString()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockEnabled = authPrefs.getBoolean("enabled",false)
        protectRecents()
        locked = lockEnabled
        incoming = intent.dataString ?: intent.getCharSequenceExtra(android.content.Intent.EXTRA_TEXT)?.toString()
        enableEdgeToEdge()
        val motionEnabled = systemAnimationsEnabled(this)
        setContent {
            if (locked) {
                Box(Modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Button(onClick = { authenticate(false) }) { Text("Unlock OpenShelf") }
                }
                return@setContent
            }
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
                        Image(
                            painter = painterResource(R.drawable.openshelf_logo),
                            contentDescription = "OpenShelf",
                            modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 300.dp).fillMaxWidth().height(150.dp)
                        )
                    }
                } else {
                    OpenShelfApp(incoming) { incoming = null; intent.data = null; intent.removeExtra(android.content.Intent.EXTRA_TEXT) }
                }
            }
        }
    }
}
