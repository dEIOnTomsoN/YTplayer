package com.privatestream.app.core

/**
 * App-wide result wrapper. Note: this intentionally shadows kotlin.Result in files that
 * import it explicitly, so repositories can return typed errors instead of throwing.
 */
sealed class Result<out T> {
    data class Success<out T>(val data: T) : Result<T>()
    data class Failure(val error: StreamError) : Result<Nothing>()
}

inline fun <T, R> Result<T>.map(transform: (T) -> R): Result<R> = when (this) {
    is Result.Success -> Result.Success(transform(data))
    is Result.Failure -> this
}

fun <T> Result<T>.getOrNull(): T? = (this as? Result.Success)?.data

inline fun <T> Result<T>.onSuccess(action: (T) -> Unit): Result<T> {
    if (this is Result.Success) action(data)
    return this
}

inline fun <T> Result<T>.onFailure(action: (StreamError) -> Unit): Result<T> {
    if (this is Result.Failure) action(error)
    return this
}
