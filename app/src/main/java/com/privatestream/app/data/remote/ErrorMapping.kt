package com.privatestream.app.data.remote

import com.privatestream.app.core.StreamError
import com.privatestream.app.core.UnavailableReason
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException

/** Order matters: subclasses first (ReCaptchaException is an IOException; the content
 *  exceptions are ExtractionExceptions). */
internal fun Throwable.toStreamError(): StreamError = when {
    this is ReCaptchaException -> StreamError.RateLimited(
        message = "YouTube is rate-limiting this device. Try again in a few minutes.",
        url = this.url
    )
    this is AgeRestrictedContentException -> unavailable(UnavailableReason.AGE_RESTRICTED, "This video is age-restricted.")
    this is GeographicRestrictionException -> unavailable(UnavailableReason.GEO_BLOCKED, "This video isn't available in your region.")
    this is PrivateContentException -> unavailable(UnavailableReason.PRIVATE, "This content is private.")
    this is PaidContentException -> unavailable(UnavailableReason.PAID, "This content requires payment or membership.")
    this is ContentNotAvailableException -> unavailable(UnavailableReason.OTHER, "This content is not available.")
    this is ExtractionException ->
        if (hasIoCause()) {
            StreamError.Network("Network error. Check your connection and try again.", this)
        } else {
            StreamError.ExtractionFailed(
                "Couldn't read YouTube's response. The extractor library may need an update.",
                this
            )
        }
    this is IOException -> StreamError.Network("Network error. Check your connection and try again.", this)
    else -> StreamError.Unknown(message ?: "Something went wrong.", this)
}

private fun Throwable.unavailable(reason: UnavailableReason, fallback: String) =
    StreamError.ContentUnavailable(message?.takeIf { it.isNotBlank() } ?: fallback, reason)

private fun Throwable.hasIoCause(): Boolean =
    generateSequence(cause) { it.cause }.any { it is IOException }
