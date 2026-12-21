package com.pqctls.sample

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Each line goes to logcat and to a file that a test script can pull, since logcat drops lines on busy phones. */
class ResultLog(private val file: File) {
    init {
        file.parentFile?.mkdirs()
        file.writeText("")
    }

    suspend fun write(line: String) = withContext(Dispatchers.IO) {
        Log.i(MainActivity.TAG, line)
        file.appendText(line + "\n")
    }
}
