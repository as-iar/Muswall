package com.antigravity.musicwallpaper

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.Log
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.antigravity.musicwallpaper.util.IdleBackground
import java.io.IOException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import android.app.WallpaperManager
import android.content.ComponentName
import com.antigravity.musicwallpaper.service.MusicWallpaperService

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val settingsRepository = SettingsRepository(applicationContext)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF1DB954), // Spotify-ish green accent
                    onPrimary = Color(0xFF0B181E),
                    onPrimaryContainer = Color.White,
                    background = Color.Transparent,
                    surface = Color.White.copy(alpha = 0.05f),
                    onSurface = Color.White
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF0F2027), Color(0xFF203A43), Color(0xFF2C5364))
                            )
                        )
                ) {
                    // Without this, text defaults to black on the dark gradient
                    CompositionLocalProvider(LocalContentColor provides Color.White) {
                        AppScreen(settingsRepository)
                    }
                }
            }
        }
    }
}

@Composable
fun AppScreen(settingsRepository: SettingsRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    
    val settings by settingsRepository.settings.collectAsState(initial = AppSettings())
    // Follows the finger while dragging; saved only on release
    var blurRadius by remember(settings.blur) { mutableFloatStateOf(settings.blur) }

    // Re-checked every time the app comes back to the foreground
    var permissionGranted by remember { mutableStateOf(isNotificationAccessGranted(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            permissionGranted = isNotificationAccessGranted(context)
        }
    }

    val idleVersion by WallpaperState.idleVersion.collectAsState()
    val thumbnail by produceState<ImageBitmap?>(null, idleVersion) {
        value = withContext(Dispatchers.IO) { IdleBackground.thumbnail(context)?.asImageBitmap() }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) { IdleBackground.save(context.applicationContext, uri) }
            } catch (e: IOException) {
                Log.e("MusicWallpaper", "Could not load picture", e)
                Toast.makeText(context, "Couldn't open that picture", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Text(
            text = "Music Wallpaper",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Permission Card
        if (!permissionGranted) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.1f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Action Required",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "This app needs Notification Access to securely read the album art from your active music players.",
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onErrorContainer, contentColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Text("Grant Permission")
                    }
                }
            }
        } else {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.1f)),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
            ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Listening for music...",
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // Settings Section
        Text(
            text = "Settings",
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )

        SettingsToggle(
            title = "Home Screen",
            description = "Apply album art to home screen",
            checked = settings.home,
            onCheckedChange = { scope.launch { settingsRepository.set(SettingsRepository.ENABLED_ON_HOME, it) } }
        )

        SettingsToggle(
            title = "Lock Screen",
            description = "Apply album art to lock screen",
            checked = settings.lock,
            onCheckedChange = { scope.launch { settingsRepository.set(SettingsRepository.ENABLED_ON_LOCK, it) } }
        )

        SettingsToggle(
            title = "Return to Idle Background",
            description = "Switch back 10 seconds after the music stops",
            checked = settings.restoreOnStop,
            onCheckedChange = { scope.launch { settingsRepository.set(SettingsRepository.RESTORE_ON_STOP, it) } }
        )

        Column {
            Text(text = "Blur Intensity", fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = blurRadius,
                    onValueChange = { blurRadius = it },
                    onValueChangeFinished = { scope.launch { settingsRepository.set(SettingsRepository.BLUR_RADIUS, blurRadius) } },
                    valueRange = 1f..25f,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(text = "${blurRadius.toInt()}")
            }
            Text("A higher blur creates a cleaner background for app icons.", fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = { launcher.launch("image/*") },
            modifier = Modifier.fillMaxWidth()
        ) {
            val label = if (thumbnail != null) "Change Idle Background" else "Choose Idle Background"
            Text(label, fontWeight = FontWeight.Bold)
        }

        thumbnail?.let {
            Spacer(modifier = Modifier.height(16.dp))
            androidx.compose.foundation.Image(
                bitmap = it,
                contentDescription = "Selected Background Preview",
                modifier = Modifier
                    .height(200.dp)
                    .fillMaxWidth()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = {
                val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                    putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(context, MusicWallpaperService::class.java))
                }
                context.startActivity(intent)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Set as Live Wallpaper", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun SettingsToggle(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontWeight = FontWeight.Medium)
            Text(text = description, fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

fun isNotificationAccessGranted(context: Context): Boolean {
    val enabledListeners = NotificationManagerCompat.getEnabledListenerPackages(context)
    return enabledListeners.contains(context.packageName)
}
