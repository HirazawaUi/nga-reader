package com.ngareader.data.nga

import com.ngareader.core.model.NgaError

object PagePolicy {
    const val MAX_PAGE: Int = 1_000_000

    fun validate(page: Int): NgaError.InvalidPage? =
        if (page in 1..MAX_PAGE) null else NgaError.InvalidPage("页码必须在 1 到 $MAX_PAGE 之间")

    fun totalPages(totalRows: Long?, pageSize: Int?): Int? {
        if (totalRows == null || totalRows <= 0L) return null
        if (pageSize == null || pageSize <= 0) return null
        return ((totalRows + pageSize - 1) / pageSize).toInt().coerceAtLeast(1)
    }
}
