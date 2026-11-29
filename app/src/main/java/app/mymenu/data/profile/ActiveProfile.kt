package app.mymenu.data.profile

import app.mymenu.domain.Profiles
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The profile whose diary and body data the app shows and writes. Always the default profile
 * today; this is the single place to change when switching between profiles is added.
 */
@Singleton
class ActiveProfile @Inject constructor() {
    val id: Long get() = Profiles.DEFAULT_ID
}
