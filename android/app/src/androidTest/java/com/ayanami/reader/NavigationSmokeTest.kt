package com.ayanami.reader

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 入口冒烟：底栏每个 Tab、书架顶部每个入口都点一遍，断言落到预期页面且进程不崩。
 *
 * v0.8.0 单测 463 个全绿，真机点「搜索 / MOD / 免登录」三连崩 ——
 * 那类问题只有真的点下去才暴露，所以这个测试必须跑在设备上。
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class NavigationSmokeTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val timeout = 10_000L

    private fun back() {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun clickTag(tag: String) {
        rule.waitUntilAtLeastOneExists(hasTestTag(tag), timeout)
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    @Test
    fun 书架入口全部可达且返回正常() {
        clickTag("tab_shelf")

        clickTag("entry_书源")
        rule.waitUntilAtLeastOneExists(hasText("书源"), timeout)
        back()

        clickTag("entry_MOD")
        rule.waitUntilAtLeastOneExists(hasText("声明式 · 不含可执行代码"), timeout)
        back()

        rule.waitUntilAtLeastOneExists(hasContentDescription("设置"), timeout)
        rule.onNode(hasContentDescription("设置")).performClick()
        rule.waitUntilAtLeastOneExists(hasText("全部配置都在这里"), timeout)
        back()

        // 「搜索」卡片 = 切到搜索 Tab，而不是推一个二级页
        clickTag("entry_搜索")
        rule.onNodeWithTag("tab_search").assertIsSelected()
    }

    @Test
    fun 底栏每个Tab都能切换() {
        for (id in listOf("shelf", "search", "bookstore", "pixiv", "shelf")) {
            clickTag("tab_$id")
            rule.onNodeWithTag("tab_$id").assertIsSelected()
        }
    }

    @Test
    fun Pixiv免登录按钮进入设置页() {
        clickTag("tab_pixiv")
        rule.waitUntilAtLeastOneExists(hasText("免登录").or(hasText("已登录")), timeout)
        val label = if (rule.onAllNodes(hasText("免登录")).fetchSemanticsNodes().isNotEmpty()) "免登录" else "已登录"
        rule.onNode(hasText(label)).performClick()
        rule.waitUntilAtLeastOneExists(hasText("全部配置都在这里"), timeout)
        back()
        rule.onNodeWithTag("tab_pixiv").assertIsSelected()
    }
}
