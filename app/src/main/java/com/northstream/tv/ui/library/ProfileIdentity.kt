package com.northstream.tv.ui.library

import com.northstream.tv.data.model.PlaylistSource
import com.northstream.tv.data.model.connectionFingerprint

/**
 * The identity of the workspace a profile is open with: the profile's stable [PlaylistSource.id]
 * plus a fingerprint of the connection it was opened with.
 *
 * The workspace keeps its ViewModel and its ViewModelStore keyed by this string, so saving an edit
 * of the server address or the login details gives the viewer a workspace built on the new
 * connection instead of the one that was created before the edit. The profile id is still the
 * identity of the profile itself: favourites and watch history stay attached to it, and the stored
 * catalogs revalidate their own `url|username` fingerprint on read.
 *
 * The password never appears in this string — only the digest of the whole connection does — so the
 * identity can be used as a key without putting a secret in it.
 *
 * The digest comes from [connectionFingerprint], which the TV guide cache uses as well (10.11), so
 * there is exactly one definition of "the same connection" in the app.
 */
internal fun PlaylistSource.workspaceKey(): String = "$id@${connectionFingerprint()}"
