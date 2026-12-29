package com.hoyogacha.app

import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.ui.NAV_BAR_MODE_2BUTTON
import com.hoyogacha.app.ui.NAV_BAR_MODE_3BUTTON
import com.hoyogacha.app.ui.NAV_BAR_MODE_GESTURAL
import com.hoyogacha.app.ui.resolveUseFloatingNavigationBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTypeAndNavigationTest {

    @Test
    fun sortItemTypes_followsGameSpecificCanonicalOrder() {
        assertEquals(
            listOf("角色", "武器", "饰品", "套装").sortedWith(
                compareBy({ GameType.GENSHIN.itemTypeSortRank(it) }, { it })
            ),
            GameType.GENSHIN.sortItemTypes(listOf("武器", "套装", "角色", "饰品", "武器", ""))
        )
        assertEquals(
            listOf("角色", "武器"),
            GameType.GENSHIN.sortItemTypes(listOf("武器", "角色"))
        )
        assertEquals(
            listOf("角色", "光锥"),
            GameType.STAR_RAIL.sortItemTypes(listOf("光锥", "角色"))
        )
        assertEquals(
            listOf("代理人", "音擎", "邦布"),
            GameType.ZZZ.sortItemTypes(listOf("邦布", "音擎", "代理人"))
        )
    }

    @Test
    fun sortItemTypes_supportsEnglishTerms() {
        assertEquals(
            listOf("Character", "Weapon"),
            GameType.GENSHIN.sortItemTypes(listOf("Weapon", "Character"))
        )
        assertEquals(
            listOf("Character", "Light Cone"),
            GameType.STAR_RAIL.sortItemTypes(listOf("Light Cone", "Character"))
        )
        assertEquals(
            listOf("Agents", "W-Engines", "Bangboo"),
            GameType.ZZZ.sortItemTypes(listOf("Bangboo", "W-Engines", "Agents"))
        )
    }

    @Test
    fun searchPlaceholders_areDistinctPerGame() {
        assertEquals("搜索角色、武器或日期", GameType.GENSHIN.recordsSearchPlaceholder)
        assertEquals("搜索角色、光锥或日期", GameType.STAR_RAIL.recordsSearchPlaceholder)
        assertEquals("搜索代理人、音擎、邦布或日期", GameType.ZZZ.recordsSearchPlaceholder)
    }

    @Test
    fun resolveUseFloatingNavigationBar_switchesBasedOnSystemNavigationMode() {
        // Classic 3-button navigation -> docked full-width NavigationBar
        assertFalse(
            resolveUseFloatingNavigationBar(
                aospNavMode = NAV_BAR_MODE_3BUTTON,
                miuiForceFsg = 0,
                resourceNavBarMode = NAV_BAR_MODE_3BUTTON,
                hasSideGestureInsets = false,
                navBarBottomDp = 48f
            )
        )

        // 2-button navigation -> docked full-width NavigationBar
        assertFalse(
            resolveUseFloatingNavigationBar(
                aospNavMode = NAV_BAR_MODE_2BUTTON,
                miuiForceFsg = null,
                resourceNavBarMode = NAV_BAR_MODE_2BUTTON,
                hasSideGestureInsets = false,
                navBarBottomDp = 48f
            )
        )

        // Full-screen gesture navigation with indicator pill -> floating GlassNavigationBar
        assertTrue(
            resolveUseFloatingNavigationBar(
                aospNavMode = NAV_BAR_MODE_GESTURAL,
                miuiForceFsg = 1,
                resourceNavBarMode = NAV_BAR_MODE_GESTURAL,
                hasSideGestureInsets = true,
                navBarBottomDp = 24f
            )
        )

        // HyperOS full-screen gesture navigation with hidden indicator pill -> floating GlassNavigationBar
        assertTrue(
            resolveUseFloatingNavigationBar(
                aospNavMode = NAV_BAR_MODE_GESTURAL,
                miuiForceFsg = 1,
                resourceNavBarMode = NAV_BAR_MODE_GESTURAL,
                hasSideGestureInsets = true,
                navBarBottomDp = 0f
            )
        )

        // Legacy MIUI gesture mode where AOSP navigation_mode stays 0 while force_fsg_nav_bar == 1
        assertTrue(
            resolveUseFloatingNavigationBar(
                aospNavMode = NAV_BAR_MODE_3BUTTON,
                miuiForceFsg = 1,
                resourceNavBarMode = NAV_BAR_MODE_3BUTTON,
                hasSideGestureInsets = false,
                navBarBottomDp = 0f
            )
        )

        // HyperOS forced 3-button fallback (e.g. third-party launcher) overrides stale gestural mode
        assertFalse(
            resolveUseFloatingNavigationBar(
                aospNavMode = NAV_BAR_MODE_GESTURAL,
                miuiForceFsg = 0,
                resourceNavBarMode = NAV_BAR_MODE_3BUTTON,
                hasSideGestureInsets = false,
                navBarBottomDp = 48f
            )
        )

        // Split-screen / multi-window on gesture navigation phone (side insets may be 0)
        assertTrue(
            resolveUseFloatingNavigationBar(
                aospNavMode = NAV_BAR_MODE_GESTURAL,
                miuiForceFsg = null,
                resourceNavBarMode = NAV_BAR_MODE_GESTURAL,
                hasSideGestureInsets = false,
                navBarBottomDp = 0f
            )
        )

        // Fallback when settings are unavailable
        assertTrue(
            resolveUseFloatingNavigationBar(
                aospNavMode = null,
                miuiForceFsg = null,
                resourceNavBarMode = NAV_BAR_MODE_GESTURAL,
                hasSideGestureInsets = false,
                navBarBottomDp = 20f
            )
        )
        assertFalse(
            resolveUseFloatingNavigationBar(
                aospNavMode = null,
                miuiForceFsg = null,
                resourceNavBarMode = null,
                hasSideGestureInsets = false,
                navBarBottomDp = 48f
            )
        )
        assertTrue(
            resolveUseFloatingNavigationBar(
                aospNavMode = null,
                miuiForceFsg = null,
                resourceNavBarMode = null,
                hasSideGestureInsets = true,
                navBarBottomDp = 16f
            )
        )
    }
}
