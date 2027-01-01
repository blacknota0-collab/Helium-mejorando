package com.example.data.util

/**
 * Lightweight sealed result wrapper for async repository / I/O operations.
 * Avoids ad-hoc nullable returns when callers want explicit success/error/loading states.
 */
sealed interface UiResult<out T> {
    data class Success<T>(val data: T) : UiResult<T>
    data class Error(
        val message: String,
        val cause: Throwable? = null,
    ) : UiResult<Nothing>
    data object Loading : UiResult<Nothing>

    val isSuccess: Boolean get() = this is Success
    val isError: Boolean get() = this is Error
    val isLoading: Boolean get() = this is Loading

    fun getOrNull(): T? = (this as? Success)?.data
}

inline fun <T> runCatchingResult(
    fallbackMessage: String = "Operación fallida",
    block: () -> T,
): UiResult<T> = try {
    UiResult.Success(block())
} catch (t: Throwable) {
    UiResult.Error(t.message?.takeIf { it.isNotBlank() } ?: fallbackMessage, t)
}

/**
 * Lightweight exception for expected validation/cancellation flows that skips
 * expensive JVM stack-trace capture.
 */
class ExpectedFlowException(message: String) : RuntimeException(message) {
    override fun fillInStackTrace(): Throwable = this
}
