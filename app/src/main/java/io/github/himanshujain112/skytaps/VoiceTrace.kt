package io.github.himanshujain112.skytaps

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log

/** Only fixed event names, enums and timings. Never send transcript, model payloads or UI data here. */
internal fun Context.voiceTrace(event: String) {
    if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) Log.d("SkytapsVoice", event)
}
