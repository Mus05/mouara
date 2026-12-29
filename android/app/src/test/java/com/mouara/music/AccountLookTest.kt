package com.mouara.music

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import com.mouara.music.account.Account
import com.mouara.music.account.MemoryIdentity
import com.mouara.music.account.MemoryStore
import com.mouara.music.core.Eco
import com.mouara.music.core.Phone
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.geng.Geng
import com.mouara.music.geng.GengPrefs
import com.mouara.music.geng.MemoryCloud
import com.mouara.music.geng.MemoryServer
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

/** Signing in, the account, privacy and battery, to look at. */
abstract class AccountLookTest : LookTest() {
    private fun root() { while (Nav.depth > 1) Nav.pop() }
    private fun down(i: Int) { rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(i) }
    private fun doing(block: suspend () -> Unit) { CoroutineScope(Dispatchers.Main).launch { block() }; go(6) }

    protected fun tourAccount(theme: String) {
        Prefs.theme.value = theme; play(); GengPrefs.forget(); Eco.mode.value = "auto"; Phone.battery.value = 64; Phone.charging.value = false
        val dir = Files.createTempDirectory("look").toFile(); val store = MemoryStore(); val id = MemoryIdentity()
        try {
            Geng.use(MemoryCloud(MemoryServer()), App.scope); Account.use(id, store, dir, App.scope)
            rule.setContent { MouaraTheme { MainShell() } }
            ui { Nav.select(Tab.Geng); root() }; snap("$theme-acc-0geng")
            ui { Nav.push(Route.SignIn) }; snap("$theme-acc-1signin")
            ui { root(); Nav.push(Route.Privacy) }; snap("$theme-acc-2privacy")
            doing { Account.signUp("Mus", 1, "mus@example.com", "rahsia-betul") }; go(4); assertEquals(Account.State.In, Account.state.value)
            ui { Library.adopt { it.copy(elsewhere = songs.take(5)) }; root(); Nav.push(Route.Account) }; snap("$theme-acc-3account"); down(3); snap("$theme-acc-4account")
            ui { root(); Nav.push(Route.Settings) }; snap("$theme-acc-5settings")
            ui { root(); Nav.push(Route.SettingsPage("battery")) }; snap("$theme-acc-6battery"); down(2); snap("$theme-acc-7battery")
            // The same account on a phone that has songs of its own.
            doing { Account.signOut(false); id.signUp("lain@example.com", "rahsia-betul"); id.signOut() }
            ui { Library.adopt { it.copy(liked = songs.takeLast(4), likedAt = songs.takeLast(4).associate { s -> s.id to 1L }) }; dir.listFiles()?.forEach { it.delete() } }
            Account.use(id, store, dir, App.scope); doing { Account.signIn("mus@example.com", "rahsia-betul") }; go(5)
            ui { root(); Nav.push(Route.Account) }; snap("$theme-acc-8choice")
            ui { com.mouara.music.ui.settings.newsSheet() }; snap("$theme-acc-9news"); ui { com.mouara.music.ui.components.Overlay.dismissTop() }
        } finally { dir.deleteRecursively(); Eco.mode.reset() }
    }
}

class AccountLookDarkTest : AccountLookTest() { @Test fun dark() = tourAccount("dark") }
class AccountLookLightTest : AccountLookTest() { @Test fun light() = tourAccount("light") }
