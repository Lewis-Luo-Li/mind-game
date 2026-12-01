package com.idroid.stuido.mind_game.sudoku

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.idroid.stuido.mind_game.core.ui.theme.AppThemeMode
import com.idroid.stuido.mind_game.core.ui.theme.MindgameTheme

/**
 * App 根：持有并应用用户的主题偏好，再把主题控制器传给内部 UI。
 *
 * [ThemePrefs] 的两个字段本身就是 Compose state；设置页一改它们，
 * 这里读取 [ThemePrefs.scheme]/[ThemePrefs.mode] 就会触发重组，
 * [MindgameTheme] 随即用新色板整棵重绘，实现「即时换肤」。
 */
@Composable
fun MindgameRoot(content: @Composable (themePrefs: ThemePrefs) -> Unit) {
    val context = LocalContext.current
    val themePrefs = remember { ThemePrefs(context) }
    val darkTheme = when (themePrefs.mode) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    SystemBarIconsEffect(darkTheme)

    MindgameTheme(
        scheme = themePrefs.scheme,
        mode = themePrefs.mode,
    ) {
        // 用主题背景色铺满整棵 UI，充当 window background。
        // 这样即使某些页面（如移除 Scaffold 后的主菜单）自身不画背景，
        // 也不会露出未着色的窗口底色，且换肤时背景随之更新。
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            content(themePrefs)
        }
    }
}

/**
 * 按「App 实际生效的」明暗模式设置系统栏图标颜色。
 *
 * `enableEdgeToEdge()` 只按系统明暗决定图标颜色；当用户在 App 内选了与系统相反的模式
 * （如系统深色 + App 浅色）时会出现白底白图标。这里随 [darkTheme] 变化重新设置：
 * 浅色主题用深色图标，深色主题用浅色图标。
 */
@Composable
private fun SystemBarIconsEffect(darkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view, darkTheme) {
        view.context.findActivity()?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
        onDispose {}
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
