package com.nmd.assistantKitSample

import android.app.Application
import com.nmd.assistantkit.core.Assistant

/** Registers the demo host once - the one line an app needs to wire the assistant up. */
class SampleApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Assistant.install(SampleAssistantHost)
    }
}