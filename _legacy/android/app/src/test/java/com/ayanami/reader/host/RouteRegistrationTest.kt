package com.ayanami.reader.host

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/**
 * v0.8.0 的头号崩溃：模块在 `nav.push(Routes.X)`，宿主 NavHost 却没注册 X，
 * 一点就 `IllegalArgumentException`。单测全绿、真机三连崩。
 *
 * 这里把约束固化：[Routes] 里每个常量都必须在 ReaderHost 的 NavHost 里有
 * `composable(Routes.X)`。新增路由忘了注册 → 这个测试直接红。
 */
class RouteRegistrationTest {

    private val routeNames: List<String> =
        Routes::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .map { it.name }
            .filter { it != "INSTANCE" }

    private fun source(name: String): String {
        val f = listOf(
            File("src/main/java/com/ayanami/reader/host/$name"),
            File("app/src/main/java/com/ayanami/reader/host/$name")
        ).first { it.exists() }
        return f.readText()
    }

    @Test
    fun `Routes 里的每个常量都在 NavHost 注册`() {
        assertTrue("没反射到任何路由常量", routeNames.size >= 9)
        val host = source("ReaderHost.kt")
        val missing = routeNames.filterNot { Regex("""composable\(\s*Routes\.$it\b""").containsMatchIn(host) }
        assertTrue("未注册的路由：$missing", missing.isEmpty())
    }

    @Test
    fun `模块里 push 的目标都是 Routes 常量而不是字符串字面量`() {
        val modules = source("FeatureModules.kt") + source("ReaderHost.kt")
        val literal = Regex("""(push|navigate)\(\s*"""").findAll(modules).map { it.value }.toList()
        assertTrue("出现了字符串字面量路由：$literal", literal.isEmpty())
    }
}
