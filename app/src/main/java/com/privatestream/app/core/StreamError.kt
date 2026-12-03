package com.privatestream.app.core

enum class UnavailableReason { AGE_RESTRICTED, GEO_BLOCKED, PRIVATE, PAID, OTHER }

/** Typed failures the UI can react to (retry button, "update extractor" hint, etc.). */
sealed class StreamError {
    abstract val message: String

    /** No connectivity, DNS failure, timeout. Retryable. */
    data class Network(override val message: String, val cause: Throwable? = null) : StreamError()

    /** HTTP 429 / reCAPTCHA challenge. Back off and retry later. */
    data class RateLimited(override val message: String, val url: String? = null) : StreamError()

    /** The video/channel exists but cannot be played (age gate, region, private, paid...). */
    data class ContentUnavailable(
        override val message: String,
        val reason: UnavailableReason
    ) : StreamError()

    /** YouTube's response could not be parsed. Usually means the extractor is out of date. */
    data class ExtractionFailed(override val message: String, val cause: Throwable? = null) : StreamError()

    data class Unknown(override val message: String, val cause: Throwable? = null) : StreamError()
}
