package com.antigravity.musicwallpaper

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.antigravity.musicwallpaper.service.MusicWallpaperService
import com.antigravity.musicwallpaper.util.IdleBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val repository = SettingsRepository(applicationContext)
        setContent { RetroTheme { Box(Modifier.fillMaxSize().grain()) { AppScreen(repository) } } }
    }
}

/** Things that can change while the app is in the background, re-read on every resume. */
private class SystemStatus(val hasAccess: Boolean, val unrestricted: Boolean, val isWallpaper: Boolean)

private fun readStatus(context: Context) = SystemStatus(
    hasAccess = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context),
    unrestricted = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
    isWallpaper = WallpaperManager.getInstance(context).wallpaperInfo?.packageName == context.packageName,
)

@SuppressLint("BatteryLife") // a sleeping app can't follow the music
@Composable
private fun AppScreen(repository: SettingsRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by repository.settings.collectAsState(initial = AppSettings())
    val music by WallpaperState.music.collectAsState()
    val idleVersion by WallpaperState.idleVersion.collectAsState()
    val idle by produceState<MusicArt?>(null, idleVersion) {
        value = withContext(Dispatchers.Default) { IdleBackground.render(context) }
    }

    var status by remember { mutableStateOf(readStatus(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { status = readStatus(context) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) { IdleBackground.save(context.applicationContext, uri) }
            } catch (e: IOException) {
                Log.e("MusicWallpaper", "Could not load picture", e)
                Toast.makeText(context, "Couldn't open that picture", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 19.dp, top = 16.dp),
        ) {
            Tag("Music Wallpaper", Modifier.padding(start = 4.dp), bg = P.accent, fg = P.onAccent, size = 20)
            Spacer(Modifier.height(20.dp))

            NowShowing(music, idle)
            Spacer(Modifier.height(28.dp))

            if (!status.hasAccess || !status.unrestricted) Section("Needs attention") {
                if (!status.hasAccess) ActionRow(
                    Icons.Default.Notifications, "Allow notification access", "Needed to read album art from your music apps",
                ) { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                if (!status.hasAccess && !status.unrestricted) Divider()
                if (!status.unrestricted) ActionRow(
                    Icons.Default.Warning, "Keep running in background", "Tap to stop Samsung putting the app to sleep",
                ) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                    )
                }
            }

            Section("Album art") {
                ToggleRow(Icons.Default.Home, "Home screen", "Softened so icons stay readable", settings.home) {
                    scope.launch { repository.set(SettingsRepository.ENABLED_ON_HOME, it) }
                }
                Divider()
                ToggleRow(Icons.Default.Lock, "Lock screen", "Sharp cover, blurred surroundings", settings.lock) {
                    scope.launch { repository.set(SettingsRepository.ENABLED_ON_LOCK, it) }
                }
                Divider()
                BlurSlider(settings.blur) { scope.launch { repository.set(SettingsRepository.BLUR_RADIUS, it) } }
            }

            Section("When music stops") {
                ToggleRow(Icons.Default.Refresh, "Go back to my picture", "10 seconds after playback stops", settings.restoreOnStop) {
                    scope.launch { repository.set(SettingsRepository.RESTORE_ON_STOP, it) }
                }
                Divider()
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Screen(idle?.lock, "Your idle picture", Modifier.width(56.dp))
                    Spacer(Modifier.width(16.dp))
                    ChunkyButton("Change picture", Modifier.weight(1f), P.chip, P.text) { picker.launch("image/*") }
                }
            }
        }
        ChunkyButton(
            if (status.isWallpaper) "Wallpaper is on" else "Set wallpaper",
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 19.dp, top = 12.dp, bottom = 16.dp),
            if (status.isWallpaper) P.greenBg else P.accent, if (status.isWallpaper) P.green else P.onAccent, height = 60,
        ) {
            context.startActivity(
                Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                    WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(context, MusicWallpaperService::class.java)
                )
            )
        }
    }
}

/** What the wallpaper looks like at this moment. */
@Composable
private fun NowShowing(music: MusicArt?, idle: MusicArt?) {
    Column(Modifier.fillMaxWidth().card(22.dp).padding(18.dp)) {
        Label(if (music != null) "Now playing" else "Nothing playing")
        Text(
            if (music != null) music.title ?: "Unknown track" else "Your picture",
            color = P.text, fontFamily = Display, fontSize = 26.sp, lineHeight = 30.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (music != null) music.artist.orEmpty() else "Play a song to see its cover here",
            color = P.muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf("Lock" to (music?.lock ?: idle?.lock), "Home" to (music?.home ?: idle?.home)).forEach { (name, bitmap) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Screen(bitmap, "$name screen preview", Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    Label(name)
                }
            }
        }
    }
}

@Composable
private fun Screen(bitmap: Bitmap?, description: String, modifier: Modifier) {
    Box(modifier.aspectRatio(9f / 19.5f).chunky(P.chip, P.line, P.shadow, 14.dp).padding(2.dp).clip(RoundedCornerShape(12.dp))) {
        // No Crossfade here: it holds on to every bitmap it has ever shown
        if (bitmap != null) Image(
            remember(bitmap) { bitmap.asImageBitmap() }, description, Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium,
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Tag(title, Modifier.padding(start = 4.dp, bottom = 10.dp))
    Column(Modifier.fillMaxWidth().card(24.dp).padding(vertical = 18.dp), content = content)
    Spacer(Modifier.height(28.dp))
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(16.dp, 16.dp), color = P.line.copy(alpha = .25f))

@Composable
private fun RowScope.TileAndText(icon: ImageVector, tileBg: Color, tileFg: Color, title: String, sub: String) {
    Box(Modifier.size(48.dp).chunky(tileBg, P.line, P.shadow, 12.dp, 2.dp), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tileFg, modifier = Modifier.size(26.dp))
    }
    Spacer(Modifier.width(16.dp))
    Column(Modifier.weight(1f)) {
        Text(title, color = P.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(sub, color = P.muted, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.sp)
    }
    Spacer(Modifier.width(12.dp))
}

@Composable
private fun ToggleRow(icon: ImageVector, title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TileAndText(icon, if (checked) P.accent else P.chip, if (checked) P.onAccent else P.muted, title, sub)
        Switch(
            checked, null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = P.accent, checkedThumbColor = P.onAccent, checkedBorderColor = P.line,
                uncheckedTrackColor = P.chip, uncheckedThumbColor = P.muted, uncheckedBorderColor = P.line,
            ),
        )
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TileAndText(icon, P.redBg, P.red, title, sub)
        Text("›", color = P.muted, fontSize = 28.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BlurSlider(saved: Float, onSave: (Float) -> Unit) {
    // Follows the finger while dragging; saved only on release
    var value by remember(saved) { mutableFloatStateOf(saved) }
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Background blur", Modifier.weight(1f), color = P.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("${value.toInt()}", color = P.accent, fontFamily = Display, fontSize = 20.sp)
        }
        Slider(
            value, { value = it }, onValueChangeFinished = { onSave(value) }, valueRange = 1f..25f,
            thumb = { Box(Modifier.size(28.dp).chunky(P.selBg, P.line, P.shadow, 9.dp, 2.dp)) },
            track = {
                Box(Modifier.fillMaxWidth().height(14.dp).chunky(P.chip, P.line, P.shadow, 7.dp, 2.dp)) {
                    Box(Modifier.fillMaxWidth((value - 1f) / 24f).fillMaxHeight().background(P.accent))
                }
            },
        )
    }
}

@Composable
private fun ChunkyButton(text: String, modifier: Modifier, bg: Color, fg: Color, height: Int = 52, onClick: () -> Unit) {
    Box(
        modifier.height(height.dp).chunky(bg, P.line, P.shadow, 16.dp).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text.uppercase(), color = fg, fontFamily = Display, fontSize = if (height > 52) 18.sp else 14.sp, letterSpacing = 1.5.sp) }
}
