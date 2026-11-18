package com.northstream.tv.ui

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

/** Which layout the receiver should present: the 10-foot TV UI or the touch-first phone UI. */
enum class DeviceForm { TELEVISION, PHONE }

/**
 * Decides the layout once, when the activity starts.
 *
 * Android TV and Google TV report [Configuration.UI_MODE_TYPE_TELEVISION] and advertise
 * [PackageManager.FEATURE_LEANBACK]; a phone advertises neither. Checking both covers boxes that
 * only publish one of the two flags.
 */
fun Context.deviceForm(): DeviceForm {
    val uiMode = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val television = uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_TELEVISION)
    return if (television) DeviceForm.TELEVISION else DeviceForm.PHONE
}
