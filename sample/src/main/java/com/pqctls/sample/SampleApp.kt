package com.pqctls.sample

import android.app.Application
import com.pqctls.PqcTls

class SampleApp : Application() {
    override fun onCreate() {
        // The whole adoption, part 1 of 2: first line of Application.onCreate(), before any network request.
        PqcTls.install()
        super.onCreate()
    }
}
