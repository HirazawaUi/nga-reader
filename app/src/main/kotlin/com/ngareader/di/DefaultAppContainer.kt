package com.ngareader.di

import android.content.Context
import com.ngareader.data.auth.AuthRepository
import com.ngareader.data.auth.DefaultAuthRepository
import com.ngareader.data.auth.SessionProvider
import com.ngareader.data.nga.DefaultNgaApi
import com.ngareader.data.nga.NgaApi
import com.ngareader.data.prefs.ForumFavorites
import com.ngareader.data.prefs.PostFavorites
import com.ngareader.data.prefs.ReaderPreferences
import com.ngareader.data.prefs.SharedPreferencesForumFavorites
import com.ngareader.data.prefs.SharedPreferencesPostFavorites
import com.ngareader.data.prefs.SharedPreferencesReaderPreferences
import com.ngareader.data.prefs.ThreadHistory
import com.ngareader.ui.common.ReaderImageLoader

/** Production wiring for the single app module. */
class DefaultAppContainer(context: Context) : AppContainer {
    private val appContext = context.applicationContext
    private val readingPreferences = SharedPreferencesReaderPreferences(appContext)
    private val favorites = SharedPreferencesForumFavorites(appContext)
    private val auth = DefaultAuthRepository(appContext) {
        readingPreferences.clearAll()
        ReaderImageLoader.clearCache(appContext)
    }

    override val authRepository: AuthRepository = auth
    override val sessionProvider: SessionProvider = auth
    override val ngaApi: NgaApi = DefaultNgaApi(sessionProvider = auth)
    override val preferences: ReaderPreferences = readingPreferences
    override val forumFavorites: ForumFavorites = favorites
    override val postFavorites: PostFavorites = SharedPreferencesPostFavorites(appContext)
    override val threadHistory = ThreadHistory(appContext)

    suspend fun restore() {
        readingPreferences.restore()
        favorites.restore()
        auth.restore()
    }
}
