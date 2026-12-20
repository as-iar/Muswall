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
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import java.io.File
import java.io.FileOutputStream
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
                    AppScreen(settingsRepository)
                }
            }
        }
    }
}

@Composable
fun AppScreen(settingsRepository: SettingsRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    
    val isHomeEnabled by settingsRepository.enabledOnHomeFlow.collectAsState(initial = true)
    val isLockEnabled by settingsRepository.enabledOnLockFlow.collectAsState(initial = true)
    val blurRadius by settingsRepository.blurRadiusFlow.collectAsState(initial = 25f)
    val restoreOnStop by settingsRepository.restoreOnStopFlow.collectAsState(initial = true)

    // A fast refresh state to force permission check when returning to app
    var permissionGranted by remember { mutableStateOf(isNotificationAccessGranted(context)) }

    var isIdleBackgroundSelected by remember { 
        mutableStateOf(File(context.filesDir, "cached_wallpaper.png").exists()) 
    }

    var thumbnailBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(isIdleBackgroundSelected) {
        if (isIdleBackgroundSelected) {
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                try {
                    val file = File(context.filesDir, "cached_wallpaper.png")
                    if (file.exists()) {
                        val options = BitmapFactory.Options().apply { inSampleSize = 4 }
                        val bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
                        thumbnailBitmap = bitmap?.asImageBitmap()
                    }
                } catch (e: Exception) {}
            }
        } else {
            thumbnailBitmap = null
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            scope.launch(Dispatchers.IO) {
                try {
                    val inputStream = context.contentResolver.openInputStream(it)
                    val bitmap = BitmapFactory.decodeStream(inputStream)
                    val cachedFile = File(context.filesDir, "cached_wallpaper.png")
                    FileOutputStream(cachedFile).use { out ->
                        bitmap?.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                        isIdleBackgroundSelected = true
                    }
                } catch (e: Exception) { }
            }
        }
    }

    LaunchedEffect(Unit) {
        // Will re-check permission if the screen recomposes or comes back to foreground.
        // For a more robust solution, you'd use a LifecycleEventObserver.
        permissionGranted = isNotificationAccessGranted(context)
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
            androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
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
            checked = isHomeEnabled,
            onCheckedChange = { scope.launch { settingsRepository.updateEnabledOnHome(it) } }
        )

        SettingsToggle(
            title = "Lock Screen",
            description = "Apply album art to lock screen",
            checked = isLockEnabled,
            onCheckedChange = { scope.launch { settingsRepository.updateEnabledOnLock(it) } }
        )

        SettingsToggle(
            title = "Restore Original",
            description = "Revert to your previous wallpaper 10s after music stops",
            checked = restoreOnStop,
            onCheckedChange = { scope.launch { settingsRepository.updateRestoreOnStop(it) } }
        )

        Column {
            Text(text = "Blur Intensity", fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = blurRadius,
                    onValueChange = { scope.launch { settingsRepository.updateBlurRadius(it) } },
                    valueRange = 1f..25f,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(text = "${blurRadius.toInt()}")
            }
            Text("A higher blur creates a cleaner background for app icons.", fontSize = 12.sp, color = Color.Gray)
        }
        
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = { launcher.launch("image/*") },
            modifier = Modifier.fillMaxWidth()
        ) {
            val label = if (isIdleBackgroundSelected) "Change Idle Background (Selected ✔)" else "Select Idle Background Image"
            Text(label, fontWeight = FontWeight.Bold)
        }

        if (thumbnailBitmap != null) {
            Spacer(modifier = Modifier.height(16.dp))
            androidx.compose.foundation.Image(
                bitmap = thumbnailBitmap!!,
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
            Text("Set Animated Live Wallpaper", fontWeight = FontWeight.Bold)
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
            Text(text = description, fontSize = 12.sp, color = Color.Gray)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

fun isNotificationAccessGranted(context: Context): Boolean {
    val enabledListeners = NotificationManagerCompat.getEnabledListenerPackages(context)
    return enabledListeners.contains(context.packageName)
}
