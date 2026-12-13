package ir.alirezaoudi.yadkar.ui

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import ir.alirezaoudi.yadkar.data.Appearance

/** Resolve night resources before AppCompat attaches the context, then overlay the
 * accent before window setup, fragment restoration or any content inflation. */
abstract class ThemedActivity : AppCompatActivity() {
    private lateinit var applied: Appearance
    private var recreating = false
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        // Both keys may be notified for a single edit. Refresh stopped activities too,
        // so going back from Settings never reveals an old palette.
        if (Appearance.isAppearanceKey(key) && !recreating && !isFinishing && !isDestroyed &&
            Appearance.load(prefs) != applied
        ) {
            recreating = true
            recreate()
        }
    }

    override fun attachBaseContext(newBase: Context) {
        applied = Appearance.load(newBase)
        // Set this only on a fresh activity. Changing it on a running delegate as
        // well as calling recreate() would trigger two configuration changes.
        delegate.localNightMode = when (applied.mode.nightOverride) {
            null -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            true -> AppCompatDelegate.MODE_NIGHT_YES
            false -> AppCompatDelegate.MODE_NIGHT_NO
        }
        super.attachBaseContext(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppearancePanel.applyTheme(this, applied)
        super.onCreate(savedInstanceState)
        Appearance.preferences(this).registerOnSharedPreferenceChangeListener(listener)
    }

    override fun onDestroy() {
        Appearance.preferences(this).unregisterOnSharedPreferenceChangeListener(listener)
        super.onDestroy()
    }
}
