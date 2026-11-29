package com.ngareader.core.model

/**
 * Typed failures. Do not collapse these into one string: the UI has different
 * recovery actions for an expired session, a forbidden forum, a parse failure and a
 * transient network failure.
 */
sealed class NgaError(
    override val message: String,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    class Network(message: String, cause: Throwable? = null) : NgaError(message, cause)

    class Timeout(message: String, cause: Throwable? = null) : NgaError(message, cause)

    /** Server explicitly says the session is missing/expired (未登录 / 请重新登录). */
    class Unauthorized(message: String) : NgaError(message)

    /** Server says the account is logged in but may not read this resource. */
    class Forbidden(message: String) : NgaError(message)

    class ForumClosed(message: String) : NgaError(message)

    class Parse(message: String, cause: Throwable? = null) : NgaError(message, cause)

    class InvalidPage(message: String) : NgaError(message)

    class Server(val code: Int, message: String) : NgaError(message)

    class Unknown(message: String, cause: Throwable? = null) : NgaError(message)
}

sealed interface NgaResult<out T> {
    data class Success<T>(val value: T) : NgaResult<T>

    data class Failure(val error: NgaError) : NgaResult<Nothing>

    fun getOrNull(): T? = (this as? Success)?.value

    fun errorOrNull(): NgaError? = (this as? Failure)?.error
}
