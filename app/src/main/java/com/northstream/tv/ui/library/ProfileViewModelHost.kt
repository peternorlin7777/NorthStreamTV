package com.northstream.tv.ui.library

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Gives one open profile its own [ViewModelStore] and clears it when the profile is really left.
 *
 * The library used to take its ViewModels from the activity's store, so every profile the viewer
 * had opened kept its catalogues, TV guide and EPG alive for the rest of the session — measured in
 * phase 8.5.1 as ~10.6 MB per opened profile and ~29 MB once Live and the guide had been used.
 * None of that state is the source of truth: favourites, resume positions, profiles and the
 * catalogues live in their own stores and on disk, and [com.northstream.tv.data.CachedContentRepository]
 * returns the stored catalogue without a network request while it is younger than the chosen
 * interval. Clearing therefore frees the memory, and the next visit re-reads exactly the same
 * catalogue from the local cache.
 *
 * The store belongs to [ProfileViewModelStores], which lives in the activity's ViewModelStore and
 * survives a configuration change. Disposing this composition because the activity is being
 * recreated is not the viewer leaving the profile, so the store is kept and the same profile gets
 * the same ViewModel back; only a real navigation away clears it. Previous profiles are never
 * kept: the holder owns at most one profile store at a time.
 *
 * What the viewer sees after a recreation is up to the shell: both shells keep their navigation in
 * `remember`, so a recreated activity composes the profile list, and the list releases the retained
 * store through [ReleaseProfileViewModelStore]. The holder guarantees that the recreation itself
 * does not destroy the profile's ViewModels; it does not restore the profile screen (see
 * `AppProfileRecreationTest`).
 *
 * The host only clears when the profile screen leaves composition. The player is an overlay owned
 * by the shell, so the library stays composed — and its ViewModel alive — while something plays.
 */
@Composable
fun ProfileViewModelHost(
    sourceId: String,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    ProfileViewModelHost(
        sourceId = sourceId,
        // During a configuration change the activity is destroyed with this flag set. If the new
        // composition shows the same profile again, it gets the retained store back.
        keepStoreOnDispose = { context.findActivity()?.isChangingConfigurations == true },
        content = content,
    )
}

@Composable
internal fun ProfileViewModelHost(
    sourceId: String,
    keepStoreOnDispose: () -> Boolean,
    content: @Composable () -> Unit,
) {
    val activityOwner = checkNotNull(LocalViewModelStoreOwner.current) {
        "ProfileViewModelHost needs the activity's ViewModelStoreOwner to retain a profile"
    }
    // Retained across configuration changes together with the activity's ViewModelStore.
    val stores: ProfileViewModelStores = viewModel(
        viewModelStoreOwner = activityOwner,
        key = PROFILE_STORES_KEY,
        factory = ProfileViewModelStores.Factory,
    )
    val owner = remember(sourceId) { stores.ownerFor(sourceId) }
    DisposableEffect(sourceId) {
        onDispose {
            // A configuration change disposes this composition too, but the viewer did not leave
            // the profile. Only a real navigation away (or a finished activity) clears it.
            if (!keepStoreOnDispose()) stores.leave(sourceId)
        }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        content()
    }
}

/**
 * Frees the retained profile store while the profile list is shown.
 *
 * [ProfileViewModelHost] keeps the open profile across an activity recreation. The shells do not
 * restore their navigation state, so a recreated activity starts on the profile list: no profile is
 * open then, and the previous one's catalogues must not stay in memory. Composing this with the
 * list clears whatever the holder still keeps; it is a no-op once the profile was left normally.
 */
@Composable
fun ReleaseProfileViewModelStore() {
    val activityOwner = checkNotNull(LocalViewModelStoreOwner.current) {
        "ReleaseProfileViewModelStore needs the activity's ViewModelStoreOwner"
    }
    val stores: ProfileViewModelStores = viewModel(
        viewModelStoreOwner = activityOwner,
        key = PROFILE_STORES_KEY,
        factory = ProfileViewModelStores.Factory,
    )
    SideEffect { stores.leaveActive() }
}

/**
 * The ViewModelStore of the one profile that is open, kept in the activity's ViewModelStore.
 *
 * It survives a configuration change (the activity's store is retained through it) and is cleared
 * when the profile is left or replaced, so it never keeps catalogues of profiles the viewer has
 * moved away from.
 */
internal class ProfileViewModelStores : ViewModel() {
    private var profileId: String? = null
    private var owner: ProfileViewModelStoreOwner? = null

    /** The store of [id]; a different profile clears the previous one first. */
    fun ownerFor(id: String): ProfileViewModelStoreOwner {
        val current = owner
        if (current != null && profileId == id) return current
        current?.viewModelStore?.clear()
        return ProfileViewModelStoreOwner().also {
            owner = it
            profileId = id
        }
    }

    /** No profile is open (the profile list is shown): free whatever is still kept. */
    fun leaveActive() {
        owner?.viewModelStore?.clear()
        owner = null
        profileId = null
    }

    /** The profile screen was left: free its ViewModels. Other profiles are not touched. */
    fun leave(id: String) {
        if (profileId != id) return
        owner?.viewModelStore?.clear()
        owner = null
        profileId = null
    }

    override fun onCleared() {
        owner?.viewModelStore?.clear()
        owner = null
        profileId = null
    }

    object Factory : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ProfileViewModelStores() as T
    }
}

/** The store of one open profile; [ProfileViewModelStores] owns its lifetime. */
internal class ProfileViewModelStoreOwner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

/** The activity behind a (possibly wrapped) context, used only for the configuration-change flag. */
internal fun Context.findActivity(): Activity? {
    var context: Context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

private const val PROFILE_STORES_KEY = "profile_view_model_stores"
