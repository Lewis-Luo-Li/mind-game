package com.idroid.stuido.mind_game.sudoku

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.idroid.stuido.mind_game.BuildConfig
import com.idroid.stuido.mind_game.R
import com.idroid.stuido.mind_game.core.ui.components.button.IconButtonConfig
import com.idroid.stuido.mind_game.core.ui.components.button.IconButtonStyle
import com.idroid.stuido.mind_game.core.ui.components.button.IconButtonUiContent
import com.idroid.stuido.mind_game.core.ui.components.text.BaseText
import com.idroid.stuido.mind_game.core.ui.components.topbar.TopBar
import com.idroid.stuido.mind_game.core.ui.components.topbar.TopBarUiConfig
import com.idroid.stuido.mind_game.core.ui.components.topbar.TopBarUiContent
import com.idroid.stuido.mind_game.core.ui.components.topbar.TopBarUiStyle
import com.idroid.stuido.mind_game.core.ui.primitives.schemeFor
import com.idroid.stuido.mind_game.core.ui.theme.AppThemeMode
import com.idroid.stuido.mind_game.core.ui.theme.AppThemeScheme
import com.idroid.stuido.mind_game.core.ui.theme.MindgameTheme
import com.idroid.stuido.mind_game.core.ui.theme.Theme
import com.idroid.stuido.mind_game.core.ui.util.VisibilityConfig

/**
 * 设置页（Appearance / 主题选择）。
 *
 * 用户可在两处自定义：
 *  - Theme（外观亮度）: System / Light / Dark
 *  - Accent color（3 个自定义主题 + 默认紫调）: Lilac / Ocean / Forest / Sunset
 *
 * 所有选择即时写回 [themePrefs]，整个 App 会立刻换肤。
 */
@Composable
fun SettingsScreen(
    themePrefs: ThemePrefs,
    onBack: () -> Unit,
) {
    SettingsContent(
        mode = themePrefs.mode,
        scheme = themePrefs.scheme,
        onSelectMode = themePrefs::setMode,
        onSelectScheme = themePrefs::setScheme,
        onBack = onBack,
    )
}

@Composable
internal fun SettingsContent(
    mode: AppThemeMode,
    scheme: AppThemeScheme,
    onSelectMode: (AppThemeMode) -> Unit,
    onSelectScheme: (AppThemeScheme) -> Unit,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    // 系统栏内边距由上层（MindGameApp 的 safeDrawing 容器）统一处理。
    Column(modifier = Modifier.fillMaxSize()) {
        SettingsTopBar(onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BaseText(
                text = AnnotatedString("Appearance & theme colors. Live preview on the Sudoku board."),
                style = Theme.typography.bodyStyleNormal,
                color = colors.onSurfaceVariant,
            )

            SectionCard("Theme (Light / Dark)") {
                FilterChipList(
                    labelsToValues = AppThemeMode.entries.map { it.label to it },
                    selected = mode,
                    onSelect = onSelectMode,
                )
            }

            SectionCard("Accent color") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeScheme.entries.forEach { entry ->
                        AccentRow(
                            label = entry.label,
                            scheme = entry,
                            dark = mode != AppThemeMode.LIGHT,
                            selected = entry == scheme,
                            onClick = { onSelectScheme(entry) },
                        )
                    }
                }
            }

            BaseText(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 8.dp),
                text = AnnotatedString("Version ${BuildConfig.VERSION_NAME}"),
                style = Theme.typography.labelStyle,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

/** 与主页（HomeTopBar）一致的顶栏：返回 + 居中标题（隐藏右侧设置按钮）。 */
@Composable
private fun SettingsTopBar(onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val iconButtonStyle = IconButtonStyle(
        surfaceColor = colors.surface,
        iconTintColor = colors.onSurface,
        surfaceSize = 48.dp,
        iconSize = 24.dp,
    )
    TopBar(
        uiContent = TopBarUiContent(
            onBackClick = onBack,
            topBarTitle = stringResource(R.string.settings_title),
            backButtonUiContent = IconButtonUiContent(
                icon = Theme.icons.back,
                contentDescription = stringResource(R.string.action_back),
                onClick = onBack,
            ),
            settingsButtonUiContent = IconButtonUiContent(
                icon = Theme.icons.settings,
                contentDescription = stringResource(R.string.home_settings_desc),
                onClick = {},
            ),
        ),
        uiConfig = TopBarUiConfig(
            settingsButtonConfig = IconButtonConfig(visibility = VisibilityConfig.HIDDEN),
        ),
        uiStyle = TopBarUiStyle(
            topbarBgColor = colors.background,
            titleTextColor = colors.onBackground,
            backButtonStyle = iconButtonStyle,
            settingsButtonStyle = iconButtonStyle,
        ),
    )
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BaseText(
                text = AnnotatedString(title),
                style = Theme.typography.bodyStyleSemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            content()
        }
    }
}

@Composable
private fun <T> FilterChipList(
    labelsToValues: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labelsToValues.forEach { (label, value) ->
            FilterChip(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = {
                    BaseText(
                        text = AnnotatedString(label),
                        style = Theme.typography.bodyStyleNormal,
                    )
                },
            )
        }
    }
}

/** 一行「主题色预览圆点 + 名称 + 选中态」，让用户一眼看出颜色。 */
@Composable
private fun AccentRow(
    label: String,
    scheme: AppThemeScheme,
    dark: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val cs = schemeFor(scheme, dark)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(cs.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .background(cs.primaryContainer, CircleShape),
            )
        }
        BaseText(
            text = AnnotatedString(label),
            style = Theme.typography.bodyStyleNormal,
            modifier = Modifier.weight(1f),
        )
        FilterChip(
            selected = selected,
            onClick = onClick,
            label = {
                BaseText(
                    text = AnnotatedString(if (selected) "On" else "Off"),
                    style = Theme.typography.bodyStyleNormal,
                )
            },
        )
    }
}

@Preview(showBackground = true, name = "Settings · light", widthDp = 360, heightDp = 720)
@Composable
private fun SettingsScreenLightPreview() {
    MindgameTheme(mode = AppThemeMode.LIGHT) {
        SettingsContent(
            mode = AppThemeMode.LIGHT,
            scheme = AppThemeScheme.LILAC,
            onSelectMode = {},
            onSelectScheme = {},
            onBack = {},
        )
    }
}

@Preview(showBackground = true, name = "Settings · dark", widthDp = 360, heightDp = 720)
@Composable
private fun SettingsScreenDarkPreview() {
    MindgameTheme(mode = AppThemeMode.DARK) {
        SettingsContent(
            mode = AppThemeMode.DARK,
            scheme = AppThemeScheme.OCEAN,
            onSelectMode = {},
            onSelectScheme = {},
            onBack = {},
        )
    }
}
