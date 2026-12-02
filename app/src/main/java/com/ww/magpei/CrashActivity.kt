package com.ww.magpei

import android.content.Intent
import android.os.Bundle
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity

class CrashActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trace = intent.getStringExtra("trace") ?: "（没有堆栈）"
        val sc = ScrollView(this)
        val box = vbox(this, 20)
        box.text("Magpie 管家 崩溃了", 20f, bold = true, color = C.BAD)
        box.muted("把下面的堆栈复制发给开发者即可定位问题。")
        val r = box.row()
        r.button("复制堆栈", false) { copy(trace) }
        r.button("重新打开") {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            finish()
        }
        box.gap(12)
        box.text(trace, 11f, mono = true, selectable = true)
        sc.addView(box)
        setContentView(sc)
    }
}
