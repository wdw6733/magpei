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
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 所有页面的基类：下拉刷新 + 滚动 + 纵向内容；load() 里重画内容，出错显示在页面上不闪退。 */
abstract class Page : Fragment() {
    protected lateinit var content: LinearLayout
    private lateinit var swipe: SwipeRefreshLayout
    private var loaded = false
    private var job: Job? = null
    private var firstPaint = true

    abstract val pageTitle: String
    abstract suspend fun load(box: LinearLayout)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext()
        swipe = SwipeRefreshLayout(ctx)
        val sc = NestedScrollView(ctx)
        sc.isFillViewport = true
        content = vbox(ctx)
        content.setPadding(ctx.dp(16), ctx.dp(6), ctx.dp(16), ctx.dp(40))
        sc.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        swipe.addView(sc)
        swipe.setColorSchemeColors(C.ACCENT)
        swipe.setProgressBackgroundColorSchemeColor(C.CARD)
        // 首次加载的占位：小鸟 + 转圈
        val ph = vbox(ctx)
        ph.gravity = android.view.Gravity.CENTER_HORIZONTAL
        ph.setPadding(0, ctx.dp(120), 0, 0)
        val bird = android.widget.ImageView(ctx); bird.setImageResource(R.drawable.ic_bird); bird.alpha = 0.18f
        ph.addView(bird, LinearLayout.LayoutParams(ctx.dp(56), ctx.dp(56)))
        val pi = com.google.android.material.progressindicator.CircularProgressIndicator(ctx)
        pi.isIndeterminate = true; pi.indicatorSize = ctx.dp(26); pi.trackThickness = ctx.dp(3); pi.setIndicatorColor(C.ACCENT)
        ph.addView(pi, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(16) })
        content.addView(ph, lp())
        swipe.setOnRefreshListener { reload() }
        return swipe
    }

    override fun onResume() {
        super.onResume()
        if (!loaded) { loaded = true; reload() }
    }

    fun reload() {
        if (!isAdded || view == null || !::swipe.isInitialized) return
        job?.cancel()
        if (!firstPaint) swipe.isRefreshing = true
        job = viewLifecycleOwner.lifecycleScope.launch {
            val fresh = vbox(requireContext())
            try {
                load(fresh)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                fresh.removeAllViews()
                errorCard(fresh, e)
            }
            if (!isAdded || view == null) return@launch
            content.removeAllViews()
            while (fresh.childCount > 0) {
                val v = fresh.getChildAt(0); fresh.removeViewAt(0); content.addView(v)
            }
            if (firstPaint) {
                firstPaint = false
                content.alpha = 0f; content.translationY = requireContext().dp(8).toFloat()
                content.animate().alpha(1f).translationY(0f).setDuration(220).start()
            }
            swipe.isRefreshing = false
        }
    }

    protected fun errorCard(box: LinearLayout, e: Throwable) {
        val c = box.card()
        val h = c.row()
        h.text("⚠️", 18f)
        h.text("  出错了", 16f, bold = true, color = C.BAD)
        c.gap(4)
        c.text(e.message ?: e.toString(), 13.5f, color = C.MUTED, selectable = true)
        c.gap(8)
        val r = c.row()
        r.button("重试", false) { reload() }
        r.button("连接设置") { HostActivity.open(requireContext(), "conn") }
    }

    /** 执行一个操作：成功提示后刷新，失败弹出原文。 */
    fun act(okMsg: String? = "已完成", refresh: Boolean = true, block: suspend () -> Unit) {
        if (!isAdded || view == null) return
        swipe.isRefreshing = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                block()
                if (okMsg != null && isAdded) requireContext().toast(okMsg)
                if (refresh) reload() else swipe.isRefreshing = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (isAdded && view != null) { swipe.isRefreshing = false; Dlg.text(requireContext(), "操作失败", e.message ?: e.toString()) }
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
