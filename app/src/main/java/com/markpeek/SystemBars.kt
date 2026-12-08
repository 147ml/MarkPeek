package com.markpeek

import android.app.Activity
import android.content.res.Configuration
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat

/**
 * 系统栏样式（2026-10-17 玻璃化版）。
 *
 * 状态栏/导航栏底色由 edge-to-edge + 应用背景决定（不再手动刷色），
 * 这里只负责「图标用深色还是浅色」：
 *  - 浅色背景（浅色模式）→ 深色图标
 *  - 深色背景（深色模式）→ 浅色图标
 *  - API 26 无法把导航栏图标改为深色，只能用深色底保证可见
 */
object SystemBars {

    fun apply(activity: Activity) {
        val nightMode = (activity.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            // API 26：无法把导航栏图标改为深色，只能用深色底保证可见
            activity.window.navigationBarColor =
                ContextCompat.getColor(activity, R.color.navigation_bar_legacy)
            return
        }

        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightNavigationBars = !nightMode
            isAppearanceLightStatusBars = !nightMode
        }
    }
}
