package com.ngareader.auth

import com.ngareader.data.auth.AuthState
import com.ngareader.data.auth.AuthStateMachine
import com.ngareader.data.auth.SessionValidation
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.UserIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthStateMachineTest {
    private val syntheticIdentity = UserIdentity(uid = 123456, username = "synthetic_user")

    @Test
    fun validSessionBecomesLoggedIn() {
        val state = AuthStateMachine.afterRestore(
            hasSavedSession = true,
            result = SessionValidation.Valid(syntheticIdentity),
        )
        assertEquals(AuthState.LoggedIn(syntheticIdentity), state)
    }

    @Test
    fun explicitInvalidSessionBecomesExpired() {
        val state = AuthStateMachine.afterRestore(
            hasSavedSession = true,
            result = SessionValidation.Invalid("登录状态已失效"),
        )
        assertEquals(AuthState.Expired("登录状态已失效"), state)
    }

    @Test
    fun networkFailureWithSavedSessionKeepsSessionAndIsNotLoggedOut() {
        val error = NgaError.Network("网络连接失败")
        val state = AuthStateMachine.afterRestore(
            hasSavedSession = true,
            result = SessionValidation.Transient("身份验证失败：网络连接失败", error),
        )
        assertTrue(state is AuthState.Error)
        state as AuthState.Error
        assertTrue(state.hasSession)
        assertEquals("身份验证失败：网络连接失败", state.message)
        assertFalse(state is AuthState.LoggedOut)
    }

    @Test
    fun timeoutWithSavedSessionKeepsSessionAndIsNotExpired() {
        val error = NgaError.Timeout("身份验证失败：网络超时")
        val state = AuthStateMachine.afterRestore(
            hasSavedSession = true,
            result = SessionValidation.Transient("身份验证失败：网络超时", error),
        )
        assertTrue(state is AuthState.Error)
        state as AuthState.Error
        assertTrue(state.hasSession)
        assertFalse(state is AuthState.Expired)
    }

    @Test
    fun noSavedSessionBecomesLoggedOut() {
        val state = AuthStateMachine.afterRestore(
            hasSavedSession = false,
            result = SessionValidation.Transient(
                "没有会话",
                NgaError.Network("没有会话"),
            ),
        )
        assertEquals(AuthState.LoggedOut, state)
    }
}
