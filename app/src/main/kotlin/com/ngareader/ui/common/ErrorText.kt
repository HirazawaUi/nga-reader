package com.ngareader.ui.common

import com.ngareader.core.model.NgaError

/** User-facing, non-secret error text for the reader. */
fun NgaError.userMessage(): String = when (this) {
    is NgaError.Network -> "网络连接失败，请检查网络后重试"
    is NgaError.Timeout -> "请求超时，请重试"
    is NgaError.Unauthorized -> "登录状态已失效，请重新登录"
    is NgaError.Forbidden -> "没有权限查看此内容"
    is NgaError.ForumClosed -> "版面已关闭，无法查看此内容"
    is NgaError.Parse -> "内容解析失败，请重试"
    is NgaError.InvalidPage -> "页码无效"
    is NgaError.Server -> "服务器错误（$code）"
    is NgaError.Unknown -> "加载失败，请重试"
}
