package com.rotato.wallpaper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import com.rotato.wallpaper.core.BitmapUtils
import com.rotato.wallpaper.core.Entry
import com.rotato.wallpaper.core.ImageStore
import com.rotato.wallpaper.core.PickedPhoto
import com.rotato.wallpaper.core.Prefs
import com.rotato.wallpaper.ui.Palette
import com.rotato.wallpaper.ui.RotatoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 启动时把持久化的主题应用到全局配色
        Palette.setDark(Prefs.darkTheme)
        setContent {
            val dark = Palette.isDark
            SideEffect {
                val ic = WindowCompat.getInsetsController(window, window.decorView)
                ic.isAppearanceLightStatusBars = !dark
                ic.isAppearanceLightNavigationBars = !dark
            }
            RotatoTheme { RotatoApp() }
        }
    }
}

sealed interface Route {
    data object Home : Route
    data object Settings : Route
    data object Picker : Route
    data object Confirm : Route
    data class Gallery(val pool: String) : Route
    data class Crop(val id: String) : Route
}

@Composable
fun RotatoApp() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    // 用 rememberSaveable：即使 Activity 被系统重建，返回栈也能恢复，
    // 不会因为转了个方向就把用户的操作丢掉
    val backStack = rememberSaveable(
        saver = listSaver<MutableList<Route>, String>(
            save = { list -> list.map { it.encode() } },
            restore = { list -> list.map { decodeRoute(it) }.toMutableStateList() }
        )
    ) { mutableStateListOf<Route>(Route.Home) }
    var images by remember { mutableStateOf<List<Entry>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    // 待导入的照片也要能跨重建恢复，否则转屏后确认页会变成 0 张
    var pendingEncoded by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val pending = remember(pendingEncoded) { pendingEncoded.mapNotNull { decodePhoto(it) } }
    var displaySeed by remember { mutableStateOf(0) }

    fun push(route: Route) {
        backStack.add(route)
    }

    fun pop() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    fun popToHome() {
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    LaunchedEffect(reload) {
        images = withContext(Dispatchers.IO) { ImageStore.list() }
    }

    // 相册权限被拒时的兜底：仍然可以走系统选择器
    val systemPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(60)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                pendingEncoded = withContext(Dispatchers.IO) {
                    uris.map { u ->
                        val size = BitmapUtils.probe(ctx, u)
                        encodePhoto(PickedPhoto(u, size.first, size.second, "照片"))
                    }
                }
                push(Route.Confirm)
            }
        }
    }

    BackHandler(enabled = backStack.size > 1) { pop() }

    val stateHolder = rememberSaveableStateHolder()
    val current = backStack.last()

    stateHolder.SaveableStateProvider(routeKey(current)) {
        when (val route = current) {
            Route.Home -> HomeScreen(
                images = images,
                displaySeed = displaySeed,
                onShuffle = { displaySeed++ },
                onReload = { reload++ },
                onOpenGallery = { pool -> push(Route.Gallery(pool)) },
                onOpenCrop = { push(Route.Crop(it)) },
                onOpenPicker = { push(Route.Picker) },
                onOpenSettings = { push(Route.Settings) }
            )

            Route.Settings -> SettingsScreen(
                onBack = { pop() },
                onReload = { reload++ }
            )

            is Route.Gallery -> GalleryScreen(
                images = images,
                initialPool = route.pool,
                onBack = { pop() },
                onChanged = { reload++ },
                onOpenCrop = { push(Route.Crop(it)) }
            )

            Route.Picker -> PickerScreen(
                onBack = { pop() },
                onNext = {
                    pendingEncoded = it.map(::encodePhoto)
                    push(Route.Confirm)
                },
                onUseSystemPicker = {
                    systemPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            )

            Route.Confirm -> ImportReviewScreen(
                photos = pending,
                onBack = { pop() },
                onImported = {
                    reload++
                    popToHome()
                }
            )

            is Route.Crop -> CropScreen(
                entry = images.firstOrNull { it.id == route.id },
                onBack = { pop() },
                onSaved = { reload++ }
            )
        }
    }
}

private fun encodePhoto(p: PickedPhoto): String =
    "${p.uri}|${p.width}|${p.height}|${p.name}"

private fun decodePhoto(raw: String): PickedPhoto? {
    val parts = raw.split("|")
    if (parts.size < 4) return null
    val uri = android.net.Uri.parse(parts[0]) ?: return null
    return PickedPhoto(
        uri = uri,
        width = parts[1].toIntOrNull() ?: 0,
        height = parts[2].toIntOrNull() ?: 0,
        name = parts.drop(3).joinToString("|")
    )
}

/** 返回栈要能写进 Bundle，所以把路由编码成字符串 */
private fun Route.encode(): String = when (this) {
    Route.Home -> "home"
    Route.Settings -> "settings"
    Route.Picker -> "picker"
    Route.Confirm -> "confirm"
    is Route.Gallery -> "gallery|$pool"
    is Route.Crop -> "crop|$id"
}

private fun decodeRoute(raw: String): Route {
    val parts = raw.split("|", limit = 2)
    return when (parts[0]) {
        "settings" -> Route.Settings
        "picker" -> Route.Picker
        "confirm" -> Route.Confirm
        "gallery" -> Route.Gallery(parts.getOrElse(1) { Prefs.POOL_LAND })
        "crop" -> Route.Crop(parts.getOrElse(1) { "" })
        else -> Route.Home
    }
}

private fun routeKey(route: Route): String = when (route) {
    Route.Home -> "home"
    Route.Settings -> "settings"
    Route.Picker -> "picker"
    Route.Confirm -> "confirm"
    is Route.Gallery -> "gallery_${route.pool}"
    is Route.Crop -> "crop_${route.id}"
}
