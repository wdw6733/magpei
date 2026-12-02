package com.ww.magpei

import android.os.Bundle
import android.view.Menu
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView

class MainActivity : AppCompatActivity() {
    private lateinit var toolbar: MaterialToolbar
    private class Tab(val first: String, val second: Int, val third: () -> Fragment)
    private val tabs = listOf(
        Tab("总览", R.drawable.ic_home) { OverviewPage() },
        Tab("智能体", R.drawable.ic_agents) { AgentsPage() },
        Tab("供应商", R.drawable.ic_providers) { ProvidersPage() },
        Tab("路由", R.drawable.ic_routing) { RoutingPage() },
        Tab("更多", R.drawable.ic_more) { MorePage() },
    )
    private var current = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        if (Api.conn == null) Api.use(Store.current())

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        toolbar = MaterialToolbar(this)
        toolbar.id = R.id.toolbar
        root.addView(toolbar, lp())
        val container = FrameLayout(this)
        container.id = R.id.container
        root.addView(container, lp(h = 0, weight = 1f))
        val nav = BottomNavigationView(this)
        nav.id = R.id.bottom
        tabs.forEachIndexed { i, t -> nav.menu.add(Menu.NONE, i, i, t.first).setIcon(t.second) }
        nav.labelVisibilityMode = BottomNavigationView.LABEL_VISIBILITY_LABELED
        root.addView(nav, lp())
        setContentView(root)

        toolbar.menu.add(Menu.NONE, 1, 1, "切换连接").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_NEVER)
        toolbar.menu.add(Menu.NONE, 2, 2, "完整网页版").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_NEVER)
        toolbar.menu.add(Menu.NONE, 3, 3, "连接设置").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_NEVER)
        toolbar.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> switchConn()
                2 -> HostActivity.open(this, "web")
                3 -> HostActivity.open(this, "conn")
            }
            true
        }

        current = savedInstanceState?.getInt("tab") ?: 0
        nav.selectedItemId = current
        show(current)
        nav.setOnItemSelectedListener { show(it.itemId); true }
        nav.setOnItemReselectedListener { (supportFragmentManager.findFragmentByTag("tab${it.itemId}") as? Page)?.reload() }
        updateTitle()
        if (Store.current()?.webKey.isNullOrBlank()) HostActivity.open(this, "conn")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", current)
    }

    override fun onResume() {
        super.onResume()
        updateTitle()
    }

    private fun updateTitle() {
        toolbar.title = tabs[current].first
        val c = Store.current()
        toolbar.subtitle = if (c == null) "未设置连接" else "${c.name} · ${c.base().removePrefix("https://").removePrefix("http://")}"
    }

    private fun show(i: Int) {
        current = i
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        for (j in tabs.indices) {
            val f = fm.findFragmentByTag("tab$j")
            if (j == i) {
                if (f == null) tx.add(R.id.container, tabs[j].third(), "tab$j") else tx.show(f)
            } else if (f != null) tx.hide(f)
        }
        tx.commitNowAllowingStateLoss()
        updateTitle()
    }

    fun refreshAll() {
        for (j in tabs.indices) (supportFragmentManager.findFragmentByTag("tab$j") as? Page)?.let { if (it.isAdded && it.view != null) it.reload() }
        updateTitle()
    }

    private fun switchConn() {
        val list = Store.conns()
        Dlg.choose(this, "切换连接", list.map { it.name + "  " + it.base() }) { i ->
            Store.currentIndex = i
            Api.use(list[i])
            refreshAll()
        }
    }
}
