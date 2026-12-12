package com.example.tvlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Immutable
data class AppItem(
    val key: String,
    val label: String,
    val pkg: String,
    val cls: String,
    val icon: ImageBitmap,
    val banner: ImageBitmap?
)

class MainActivity : ComponentActivity() {
    private var refresh by mutableIntStateOf(0)

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { refresh++ }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, pkgReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        setContent {
            BackHandler { }
            LauncherScreen(refresh)
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(pkgReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }
}

suspend fun loadApps(ctx: Context): List<AppItem> = withContext(Dispatchers.IO) {
    val pm = ctx.packageManager
    val result = linkedMapOf<String, AppItem>()
    for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(cat)
        for (ri in pm.queryIntentActivities(intent, 0)) {
            val pkg = ri.activityInfo.packageName
            val cls = ri.activityInfo.name
            val key = "$pkg/$cls"
            if (pkg == ctx.packageName || result.containsKey(key)) continue
            val icon = ri.loadIcon(pm).toBitmap(128, 128).asImageBitmap()
            val banner = try {
                ri.activityInfo.loadBanner(pm)?.toBitmap(256, 144)?.asImageBitmap()
            } catch (_: Exception) { null }
            result[key] = AppItem(key, ri.loadLabel(pm).toString(), pkg, cls, icon, banner)
        }
    }
    result.values.sortedBy { it.label.lowercase() }
}

fun launchApp(ctx: Context, app: AppItem) {
    val i = Intent(Intent.ACTION_MAIN).setClassName(app.pkg, app.cls)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { ctx.startActivity(i) } catch (_: Exception) {
        Toast.makeText(ctx, "Uygulama açılamadı", Toast.LENGTH_SHORT).show()
    }
}

fun openSettings(ctx: Context, action: String) {
    try {
        ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(ctx, "Ayarlar açılamadı", Toast.LENGTH_SHORT).show()
        }
    }
}

fun chooseLauncher(ctx: Context) {
    val pm = ctx.packageManager
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val list = pm.queryIntentActivities(home, 0)
    if (list.isEmpty()) {
        Toast.makeText(ctx, "Başka ana ekran bulunamadı", Toast.LENGTH_LONG).show()
        return
    }
    val names = list.map {
        it.loadLabel(pm).toString() +
            if (it.activityInfo.packageName == ctx.packageName) " (bu uygulama)" else ""
    }.toTypedArray()

    android.app.AlertDialog.Builder(ctx)
        .setTitle("Ana ekran seç")
        .setItems(names) { _, which ->
            val ai = list[which].activityInfo
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setClassName(ai.packageName, ai.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { ctx.startActivity(i) } catch (_: Exception) {
                Toast.makeText(ctx, "Açılamadı", Toast.LENGTH_LONG).show()
            }
        }
        .show()
}

fun openGoogleTv(ctx: Context) {
    val pm = ctx.packageManager
    val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val others = pm.queryIntentActivities(homeIntent, 0)
        .filter { it.activityInfo.packageName != ctx.packageName }
    val target = others.firstOrNull { it.activityInfo.packageName.startsWith("com.google.android") }
        ?: others.firstOrNull()

    val intent = if (target != null) {
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClassName(target.activityInfo.packageName, target.activityInfo.name)
    } else {
        pm.getLaunchIntentForPackage("com.google.android.apps.tv.launcherx")
            ?: pm.getLaunchIntentForPackage("com.google.android.tvlauncher")
    }
    if (intent == null) {
        Toast.makeText(ctx, "Google TV arayüzü bulunamadı (devre dışı bırakılmış olabilir)", Toast.LENGTH_LONG).show()
        return
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { ctx.startActivity(intent) } catch (_: Exception) {
        Toast.makeText(ctx, "Google TV arayüzü açılamadı", Toast.LENGTH_LONG).show()
    }
}

@Composable
fun LauncherScreen(refresh: Int) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE) }
    var favs by remember { mutableStateOf(prefs.getStringSet("fav", emptySet())!!.toSet()) }
    var recents by remember {
        mutableStateOf((prefs.getString("recent", "") ?: "").split("|").filter { it.isNotEmpty() })
    }
    var apps by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    var tab by remember { mutableIntStateOf(0) }

    LaunchedEffect(refresh) { apps = loadApps(ctx) }

    val byKey = remember(apps) { apps.associateBy { it.key } }
    val favApps = remember(favs, apps) { apps.filter { it.key in favs } }
    val recentApps = remember(recents, byKey) { recents.mapNotNull { byKey[it] } }

    val toggleFav: (String) -> Unit = { key ->
        favs = if (key in favs) favs - key else favs + key
        prefs.edit().putStringSet("fav", favs).apply()
    }
    val launch: (AppItem) -> Unit = { app ->
        launchApp(ctx, app)
        recents = (listOf(app.key) + recents.filter { it != app.key }).take(10)
        prefs.edit().putString("recent", recents.joinToString("|")).apply()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1B1F2A), Color(0xFF0B0D12))))
            .padding(horizontal = 40.dp, vertical = 20.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TopItem("Ana Sayfa", selected = tab == 0, onFocus = { tab = 0 }) { tab = 0 }
            Spacer(Modifier.width(8.dp))
            TopItem("Uygulamalar", selected = tab == 1, onFocus = { tab = 1 }) { tab = 1 }
            Spacer(Modifier.weight(1f))
            TopItem("Google TV'ye geç", filled = true) { openGoogleTv(ctx) }
            Spacer(Modifier.width(8.dp))
            TopItem("Launcher seç") { chooseLauncher(ctx) }
            Spacer(Modifier.width(20.dp))
            Clock()
        }

        Spacer(Modifier.height(12.dp))

        if (tab == 0) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item { Hero(apps.size) }
                item { QuickRow() }
                if (recentApps.isNotEmpty()) {
                    item { AppRow("Son açılanlar", recentApps, favs, toggleFav, launch) }
                }
                if (favApps.isNotEmpty()) {
                    item { AppRow("Favoriler", favApps, favs, toggleFav, launch) }
                }
                item { AppRow("Tüm uygulamalar", apps, favs, toggleFav, launch) }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(170.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItems(apps, key = { it.key }) { app ->
                    AppCard(
                        app, app.key in favs, Modifier.fillMaxWidth(),
                        onClick = { launch(app) },
                        onLongPress = { toggleFav(app.key) }
                    )
                }
            }
        }
    }
}

@Composable
fun Clock() {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { now = Date(); delay(10_000) } }
    val locale = remember { Locale("tr", "TR") }
    Column(horizontalAlignment = Alignment.End) {
        Text(
            SimpleDateFormat("HH:mm", locale).format(now),
            color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Light
        )
        Text(
            SimpleDateFormat("d MMMM EEEE", locale).format(now),
            color = Color(0xFF9AA0AC), fontSize = 12.sp
        )
    }
}

@Composable
fun Hero(count: Int) {
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greet = when (hour) {
        in 5..11 -> "Günaydın"
        in 12..17 -> "İyi günler"
        in 18..22 -> "İyi akşamlar"
        else -> "İyi geceler"
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(130.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF3B5BDB), Color(0xFF9C36B5))))
            .padding(24.dp),
        contentAlignment = Alignment.BottomStart
    ) {
        Column {
            Text("TQV Launcher", color = Color(0xFFD0D8FF), fontSize = 13.sp)
            Text(greet, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(
                "$count uygulama  •  Favori için karta uzun bas",
                color = Color(0xFFE8EBFF), fontSize = 13.sp
            )
        }
    }
}

@Composable
fun QuickRow() {
    val ctx = LocalContext.current
    val tiles = remember {
        listOf(
            Triple("📶", "Wi-Fi", Settings.ACTION_WIFI_SETTINGS),
            Triple("🎧", "Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS),
            Triple("🖥", "Ekran", Settings.ACTION_DISPLAY_SETTINGS),
            Triple("🔊", "Ses", Settings.ACTION_SOUND_SETTINGS),
            Triple("⚙", "Ayarlar", Settings.ACTION_SETTINGS)
        )
    }
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
    ) {
        items(tiles) { (icon, label, action) ->
            QuickTile(icon, label) { openSettings(ctx, action) }
        }
    }
}

@Composable
fun QuickTile(icon: String, label: String, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .onFocusChanged { f = it.isFocused }
            .clickable(onClick = onClick)
            .background(if (f) Color.White else Color(0xFF262B38))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, fontSize = 18.sp)
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (f) Color.Black else Color.White, fontSize = 15.sp)
    }
}

@Composable
fun AppRow(
    title: String,
    list: List<AppItem>,
    favs: Set<String>,
    onFav: (String) -> Unit,
    onLaunch: (AppItem) -> Unit
) {
    Column {
        Text(
            title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 8.dp)
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp)
        ) {
            items(list, key = { it.key }) { app ->
                AppCard(
                    app, app.key in favs, Modifier.width(170.dp),
                    onClick = { onLaunch(app) },
                    onLongPress = { onFav(app.key) }
                )
            }
        }
    }
}

@Composable
fun TopItem(
    text: String,
    selected: Boolean = false,
    filled: Boolean = false,
    onFocus: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var f by remember { mutableStateOf(false) }
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .onFocusChanged {
                f = it.isFocused
                if (it.isFocused) onFocus?.invoke()
            }
            .clickable(onClick = onClick)
            .background(
                when {
                    f -> Color.White
                    filled -> Color(0xFF3B5BDB)
                    else -> Color.Transparent
                }
            )
            .padding(horizontal = 16.dp, vertical = 7.dp)
    ) {
        Text(
            text,
            color = when {
                f -> Color.Black
                selected || filled -> Color.White
                else -> Color(0xFF9AA0AC)
            },
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppCard(
    app: AppItem,
    isFav: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "scale")
    val shape = remember { RoundedCornerShape(14.dp) }

    Column(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = onClick, onLongClick = onLongPress)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(shape)
                .background(Color(0xFF2A2F3C))
                .border(3.dp, if (focused) Color.White else Color.Transparent, shape),
            contentAlignment = Alignment.Center
        ) {
            if (app.banner != null) {
                Image(app.banner, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Image(app.icon, null, Modifier.size(52.dp))
            }
            if (isFav) {
                Text(
                    "★", color = Color(0xFFFFD43B), fontSize = 18.sp,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            app.label,
            color = if (focused) Color.White else Color(0xFFB0B6C3),
            fontSize = 13.sp,
            maxLines = 1
        )
    }
}
