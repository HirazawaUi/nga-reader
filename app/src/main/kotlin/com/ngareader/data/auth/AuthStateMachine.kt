package com.ngareader.data.auth

import com.ngareader.core.model.NgaError
import com.ngareader.core.model.UserIdentity

/** Result of one server-side identity check. */
sealed interface SessionValidation {
    data class Valid(val identity: UserIdentity) : SessionValidation

    /** The server explicitly said the saved session is not valid any more. */
    data class Invalid(val message: String) : SessionValidation

    /**
     * The session could not be checked (network, timeout, HTTP 5xx or malformed
     * payload). The saved session must be kept for a later retry.
     */
    data class Transient(val message: String, val error: NgaError) : SessionValidation
}

/**
 * Pure auth state transition logic, kept free of Android and networking so the
 * restore semantics can be unit-tested.
 */
object AuthStateMachine {
    fun afterRestore(hasSavedSession: Boolean, result: SessionValidation): AuthState {
        if (!hasSavedSession) return AuthState.LoggedOut
        return when (result) {
            is SessionValidation.Valid -> AuthState.LoggedIn(result.identity)
            is SessionValidation.Invalid -> AuthState.Expired(result.message)
            is SessionValidation.Transient -> AuthState.Error(
                message = result.message,
                hasSession = true,
            )
        }
    }

    fun afterRefresh(
        hasSavedSession: Boolean,
        result: SessionValidation,
    ): AuthState = afterRestore(hasSavedSession, result)
}
