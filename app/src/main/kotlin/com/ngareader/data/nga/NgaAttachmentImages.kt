package com.ngareader.data.nga

import com.ngareader.core.model.PostImage
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal object NgaAttachmentImages {
    private val attachmentHost = Regex(
        """(?:img\d?\.(?:nga\.cn|nga\.178\.com|ngacn\.cc)|ngaimg\.178\.com|img\.nga\.(?:donews|bnbsky)\.com|user-file\.nga\.178\.com|pic1\.178\.com)""",
    )
    // NGA's web client removes these suffixes when opening the full-size image.
    private val thumbnailSuffix = Regex(
        """(\.(?:jpe?g|png|gif|bmp|webp|avif|heic))\.(?:thumb|thumb_s|thumb_ss|medium)\.[a-z0-9]+$""",
        RegexOption.IGNORE_CASE,
    )

    fun image(previewUrl: String, originalUrl: String? = null): PostImage =
        PostImage(previewUrl, originalUrl?.let(::fullSizeUrl) ?: fullSizeUrl(previewUrl))

    private fun fullSizeUrl(source: String): String {
        val url = source.toHttpUrlOrNull() ?: return source
        if (!attachmentHost.matches(url.host) || !url.encodedPath.startsWith("/attachments/")) return source
        val path = thumbnailSuffix.replace(url.encodedPath, "$1")
        return if (path == url.encodedPath) source else url.newBuilder().encodedPath(path).build().toString()
    }
}
