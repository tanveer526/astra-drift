package com.tanveer.astradrift.data

import android.content.Context

class Prefs(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("astra_drift_prefs", Context.MODE_PRIVATE)

    var best: Int
        get() = sp.getInt(KEY_BEST, 0)
        set(value) = sp.edit().putInt(KEY_BEST, value).apply()

    var runs: Int
        get() = sp.getInt(KEY_RUNS, 0)
        set(value) = sp.edit().putInt(KEY_RUNS, value).apply()

    var muted: Boolean
        get() = sp.getBoolean(KEY_MUTED, false)
        set(value) = sp.edit().putBoolean(KEY_MUTED, value).apply()

    private companion object {
        const val KEY_BEST = "best_score"
        const val KEY_RUNS = "runs_played"
        const val KEY_MUTED = "muted"
    }
}
