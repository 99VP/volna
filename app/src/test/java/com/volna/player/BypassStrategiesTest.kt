package com.volna.player

import com.volna.player.net.BypassStrategies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BypassStrategiesTest {

    @Test
    fun strategiesAreUniqueAndWellFormed() {
        val names = BypassStrategies.all.map { it.name }
        assertEquals(names.size, names.toSet().size)
        for (strategy in BypassStrategies.all) {
            assertTrue(strategy.name.isNotBlank())
            assertFalse(strategy.args.isEmpty())
            assertTrue(strategy.args.first().startsWith("-"))
            assertTrue(strategy.args.size >= 2)
        }
    }

    @Test
    fun autoChainStartsWithSelectedStrategy() {
        for (index in BypassStrategies.all.indices) {
            val args = BypassStrategies.autoArgs(index)
            val firstAuto = args.indexOf("--auto=torst,ssl_err")
            assertTrue("нет групп auto", firstAuto > 0)
            assertTrue(
                "цепочка не начинается с выбранной стратегии",
                args.take(firstAuto).containsAll(BypassStrategies.all[index].args),
            )
            assertTrue(args.contains("--timeout"))
        }
    }

    @Test
    fun autoChainHasFallbacks() {
        val args = BypassStrategies.autoArgs(0)
        assertTrue(args.count { it == "--auto=torst,ssl_err" } >= 3)
        // Каждая группа auto должна нести хотя бы одну опцию запутывания.
        val groups = args.joinToString(" ").split("--auto=torst,ssl_err").drop(1)
        for (group in groups) {
            assertTrue(group.contains("-"))
        }
    }

    @Test
    fun autoStrategyIndexMatchesChainGroups() {
        for (head in BypassStrategies.all.indices) {
            val args = BypassStrategies.autoArgs(head)
            val groups = args.count { it == "--auto=torst,ssl_err" } + 1
            for (group in 0 until groups) {
                val index = BypassStrategies.autoStrategyIndex(head, group)
                assertTrue("нет стратегии для группы $group", index != null && index in BypassStrategies.all.indices)
            }
            assertEquals(head, BypassStrategies.autoStrategyIndex(head, 0))
        }
    }

    @Test
    fun defaultChainUsesOnlyVerifiedStrategies() {
        // Индексы, которые прошли локальный TLS-тест и наивный SNI-DPI
        // (см. docs/BYPASS-STRATEGIES.md).
        val safe = setOf(
            0, 1, 2, 7, 9, 10, 11, 12, 13, 16, 20, 21, 22, 26, 27, 28, 30, 31, 32, 33,
        )
        val head = BypassStrategies.defaultHead
        assertEquals(head, BypassStrategies.autoStrategyIndex(head, 0))
        val groups = BypassStrategies.autoArgs(head).count { it == "--auto=torst,ssl_err" } + 1
        for (group in 0 until groups) {
            val index = BypassStrategies.autoStrategyIndex(head, group)
            assertTrue("в цепочке непроверенная стратегия: $index", index in safe)
        }
    }
}
