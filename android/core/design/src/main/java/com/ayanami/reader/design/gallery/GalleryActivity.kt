package com.ayanami.reader.design.gallery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.components.OutlinedCapsuleButton
import com.ayanami.reader.design.theme.AppTheme
import com.ayanami.reader.design.tokens.AccentTokens

/**
 * Design Gallery 的宿主 Activity。
 *
 * 用 `ComponentActivity` + `setContent`，**不碰 Legado 的任何 UI**：
 * Legado 的页面全是 `AppCompatActivity` + View 体系，两者互不干扰。
 *
 * 只在 `:app` 的 manifest 里注册（`exported="false"`），
 * 通过 `adb shell am start -n <pkg>/com.ayanami.reader.design.gallery.GalleryActivity`
 * 拉起 —— 不加进 Legado 的界面，也不出现在启动器里。
 *
 * 顶部的两个按钮（亮/暗、换 seed）是**真实的**状态开关，用来在截图时
 * 显式指定要拍哪一种组合，顺带证明暗色主题不是"没实现"。
 */
class GalleryActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GalleryHost() }
    }

    /** 深色时把系统栏图标切成浅色、窗口底色切成深色，避免出现「白带 + 白字」 */
    internal fun applySystemBarContrast(dark: Boolean) {
        val bg = if (dark) 0xFF141218.toInt() else 0xFFFFFBFE.toInt()
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg))
        val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
}

@Composable
private fun GalleryHost() {
    val systemDark = isSystemInDarkTheme()
    val activity = androidx.compose.ui.platform.LocalContext.current as? GalleryActivity
    // null = 跟随系统；true/false = 手动钉住
    var darkOverride by remember { mutableStateOf<Boolean?>(null) }
    var seedIndex by remember {
        // 默认停在本项目的默认粉（AccentTokens.DefaultSeed），而不是模版紫
        mutableStateOf(SEED_OPTIONS.indexOfFirst { it.seed == AccentTokens.DefaultSeed })
    }

    val darkMode = darkOverride ?: systemDark
    val currentSeed = SEED_OPTIONS[seedIndex]

    // 系统栏明暗随主题走（否则深色下会出现白底浅字的顶栏）
    androidx.compose.runtime.SideEffect {
        activity?.applySystemBarContrast(darkMode)
    }

    // AppTheme 只在这里应用一次（DesignGalleryScreen 内部不自带主题，
    // 否则 toolbar 与内容会落在两套不同的 colorScheme 上）。
    AppTheme(darkTheme = darkMode, seed = currentSeed.seed) {
        GalleryScaffold(
            darkMode = darkMode,
            pinned = darkOverride != null,
            seed = currentSeed.seed,
            seedName = currentSeed.name,
            onToggleDark = { darkOverride = !darkMode },
            onFollowSystem = { darkOverride = null },
            onCycleSeed = { seedIndex = (seedIndex + 1) % SEED_OPTIONS.size },
        )
    }
}

@Composable
private fun GalleryScaffold(
    darkMode: Boolean,
    pinned: Boolean,
    seed: Color?,
    seedName: String,
    onToggleDark: () -> Unit,
    onFollowSystem: () -> Unit,
    onCycleSeed: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "${if (darkMode) "DARK" else "LIGHT"} · seed=$seedName",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            OutlinedCapsuleButton(
                text = if (pinned) "跟随系统" else "切换明暗",
                onClick = if (pinned) onFollowSystem else onToggleDark,
            )
            OutlinedCapsuleButton(text = "换 seed", onClick = onCycleSeed)
        }

        DesignGalleryScreen(
            darkMode = darkMode,
            seed = seed,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** 一个可切换的 seed 选项 */
private data class SeedOption(
    val name: String,
    val seed: Color?,
)

/**
 * Gallery 里「换 seed」的循环表。
 * 值直接引用 `AccentTokens.Presets`（不在 Gallery 里另抄一遍色值）；
 * 第一项是 `null` = 模版 `md.styl` 的静态基线，
 * 用来截图证明静态基线与动态取色是两条都活着、可切换的路径。
 */
private val SEED_OPTIONS: List<SeedOption> = buildList {
    add(SeedOption("md.styl基线", null))
    AccentTokens.Presets.forEach { accent ->
        add(SeedOption(accent.name, accent.seed))
    }
}
