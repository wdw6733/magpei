package com.ww.magpei

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.MaterialToolbar

/** 二级页面宿主：按 key 打开对应页面。 */
class HostActivity : AppCompatActivity() {
    companion object {
        fun open(ctx: Context, key: String, arg: String = "") {
            ctx.startActivity(Intent(ctx, HostActivity::class.java).putExtra("key", key).putExtra("arg", arg))
        }

        fun make(key: String): Fragment = when (key) {
            "conn" -> ConnPage()
            "provider" -> ProviderPage()
            "addprovider" -> AddProviderPage()
            "group" -> GroupPage()
            "keys" -> KeysPage()
            "key" -> KeyPage()
            "usage" -> UsagePage()
            "requests" -> RequestsPage()
            "quotas" -> QuotasPage()
            "sessions" -> SessionsPage()
            "profiles" -> ProfilesPage()
            "settings" -> SettingsPage()
            "chat" -> ChatFragment()
            "console" -> ConsoleFragment()
            "web" -> WebFragment()
            "json" -> JsonPage()
            "library" -> JsonPage()
            "plugins" -> JsonPage()
            "masking" -> JsonPage()
            "memory" -> JsonPage()
            "gateway" -> GatewayPage()
            else -> JsonPage()
        }
    }

    lateinit var toolbar: MaterialToolbar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        C.init(this)
        Store.init(this)
        if (Api.conn == null) Api.use(Store.current())
        val key = intent.getStringExtra("key") ?: "json"
        val arg = intent.getStringExtra("arg") ?: ""
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        toolbar = MaterialToolbar(this)
        toolbar.id = R.id.toolbar
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
        toolbar.setBackgroundColor(C.BG)
        toolbar.navigationIcon?.setTint(C.FG)
        toolbar.setTitleTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleLarge)
        toolbar.setTitleTextColor(C.FG)
        root.setBackgroundColor(C.BG)
        root.addView(toolbar, lp())
        val c = FrameLayout(this)
        c.id = R.id.container
        root.addView(c, lp(h = 0, weight = 1f))
        setContentView(root)
        if (savedInstanceState == null) {
            val f = make(key)
            f.arguments = bundleOf("key" to key, "arg" to arg)
            supportFragmentManager.beginTransaction().replace(R.id.container, f, "page").commitNow()
        }
        val f = supportFragmentManager.findFragmentByTag("page")
        toolbar.title = (f as? Page)?.pageTitle ?: (f as? Titled)?.pageTitle ?: ""
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val w = supportFragmentManager.findFragmentByTag("page") as? WebFragment
                if (w != null && w.goBack()) return
                finish()
            }
        })
    }
}

interface Titled { val pageTitle: String }

fun Fragment.arg(): String = arguments?.getString("arg") ?: ""
fun Fragment.key(): String = arguments?.getString("key") ?: ""
