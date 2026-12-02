package com.ww.magpei

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import kotlinx.coroutines.launch

/** 所有页面的基类：下拉刷新 + 滚动 + 纵向内容；load() 里重画内容，出错显示在页面上不闪退。 */
abstract class Page : Fragment() {
    protected lateinit var content: LinearLayout
    private lateinit var swipe: SwipeRefreshLayout
    private var loaded = false

    abstract val pageTitle: String
    abstract suspend fun load(box: LinearLayout)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext()
        swipe = SwipeRefreshLayout(ctx)
        val sc = NestedScrollView(ctx)
        sc.isFillViewport = true
        content = vbox(ctx)
        content.setPadding(ctx.dp(14), ctx.dp(8), ctx.dp(14), ctx.dp(96))
        sc.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        swipe.addView(sc)
        swipe.setOnRefreshListener { reload() }
        return swipe
    }

    override fun onResume() {
        super.onResume()
        if (!loaded) { loaded = true; reload() }
    }

    fun reload() {
        if (!isAdded || view == null || !::swipe.isInitialized) return
        swipe.isRefreshing = true
        viewLifecycleOwner.lifecycleScope.launch {
            val fresh = vbox(requireContext())
            try {
                load(fresh)
            } catch (e: Throwable) {
                fresh.removeAllViews()
                errorCard(fresh, e)
            }
            if (!isAdded) return@launch
            content.removeAllViews()
            while (fresh.childCount > 0) {
                val v = fresh.getChildAt(0); fresh.removeViewAt(0); content.addView(v)
            }
            swipe.isRefreshing = false
        }
    }

    protected fun errorCard(box: LinearLayout, e: Throwable) {
        val c = box.card()
        c.text("出错了", 16f, bold = true, color = C.BAD)
        c.text(e.message ?: e.toString(), 13.5f, selectable = true)
        c.gap(6)
        val r = c.row()
        r.button("重试") { reload() }
        r.button("连接设置") { HostActivity.open(requireContext(), "conn") }
    }

    /** 执行一个操作：成功提示后刷新，失败弹出原文。 */
    fun act(okMsg: String? = "已完成", refresh: Boolean = true, block: suspend () -> Unit) {
        if (!isAdded || view == null) return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                block()
                if (okMsg != null && isAdded) requireContext().toast(okMsg)
                if (refresh) reload()
            } catch (e: Throwable) {
                if (isAdded) Dlg.text(requireContext(), "操作失败", e.message ?: e.toString())
            }
        }
    }

    fun launch(block: suspend () -> Unit) {
        if (!isAdded || view == null) return
        viewLifecycleOwner.lifecycleScope.launch {
            try { block() } catch (e: Throwable) {
                if (isAdded) Dlg.text(requireContext(), "出错了", e.message ?: e.toString())
            }
        }
    }
}
