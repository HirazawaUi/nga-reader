package com.ngareader.di

import com.ngareader.data.auth.AuthRepository
import com.ngareader.data.auth.SessionProvider
import com.ngareader.data.nga.NgaApi
import com.ngareader.data.prefs.ForumFavorites
import com.ngareader.data.prefs.PostFavorites
import com.ngareader.data.prefs.ReaderPreferences
import com.ngareader.data.prefs.ThreadHistory

/** Dependencies shared by the app's screens. */
interface AppContainer {
    val authRepository: AuthRepository
    val sessionProvider: SessionProvider
    val ngaApi: NgaApi
    val preferences: ReaderPreferences
    val forumFavorites: ForumFavorites
    val postFavorites: PostFavorites
    val threadHistory: ThreadHistory
}
