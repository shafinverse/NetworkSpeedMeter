package com.shafin.networkspeedmeter

import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(b: Bundle?) {
        Cfg.applyNight(this); setTheme(Cfg.accentStyle(this)); super.onCreate(b)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tb = Toolbar(this).apply {
            setBackgroundColor(ContextCompat.getColor(this@SettingsActivity, R.color.card))
            setTitleTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text))
            elevation = 8f
        }
        val frame = FrameLayout(this).apply { id = 1001 }
        val dp56 = (56 * resources.displayMetrics.density).toInt()
        root.addView(tb, LinearLayout.LayoutParams(MATCH_PARENT, dp56))
        root.addView(frame, LinearLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)
        setSupportActionBar(tb)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        title = getString(R.string.settings)
        if (b == null) supportFragmentManager.beginTransaction().replace(1001, Frag()).commit()
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    class Frag : PreferenceFragmentCompat() {
        private val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "theme" -> Cfg.applyNight(requireContext())
                "accent" -> activity?.recreate()
                "language" -> {
                    val v = sp.getString("language", "system") ?: "system"
                    AppCompatDelegate.setApplicationLocales(
                        if (v == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(v))
                }
            }
        }

        private fun refreshBattery() {
            val ctx = requireContext()
            val ok = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
            findPreference<Preference>("battery")?.summary = getString(if (ok) R.string.battery_done else R.string.battery_sum)
        }

        override fun onCreatePreferences(s: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.preferences, rootKey)
            val ctx0 = requireContext()
            findPreference<Preference>("about")?.summary = "Network SpeedMeter " + ctx0.packageManager.getPackageInfo(ctx0.packageName, 0).versionName
            findPreference<EditTextPreference>("limit_gb")?.apply {
                setOnBindEditTextListener { it.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
                setOnPreferenceChangeListener { _, v -> (v as String).toDoubleOrNull()?.let { it >= 0 } == true }
            }
            findPreference<EditTextPreference>("cycle_day")?.apply {
                setOnBindEditTextListener { it.inputType = InputType.TYPE_CLASS_NUMBER }
                setOnPreferenceChangeListener { _, v -> (v as String).toIntOrNull()?.let { it in 1..28 } == true }
            }
            findPreference<Preference>("clear_history")?.setOnPreferenceClickListener {
                AlertDialog.Builder(requireContext())
                    .setTitle(R.string.clear_history).setMessage(R.string.clear_confirm)
                    .setPositiveButton(R.string.delete) { _, _ -> Store.clearAll(requireContext()) }
                    .setNegativeButton(R.string.cancel, null).show()
                true
            }
            findPreference<Preference>("battery")?.setOnPreferenceClickListener {
                val pkg = requireContext().packageName
                try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg"))) }
                catch (e: Exception) {
                    try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (e2: Exception) {}
                }
                true
            }
            findPreference<Preference>("whats_new")?.setOnPreferenceClickListener {
                AlertDialog.Builder(requireContext()).setTitle(R.string.whats_new).setMessage(R.string.whats_new_msg)
                    .setPositiveButton(android.R.string.ok, null).show()
                true
            }
            findPreference<Preference>("rate")?.setOnPreferenceClickListener {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Cfg.RATE_URL))) }
                catch (e: Exception) { Toast.makeText(requireContext(), Cfg.RATE_URL, Toast.LENGTH_LONG).show() }
                true
            }
            findPreference<Preference>("share")?.setOnPreferenceClickListener {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, getString(R.string.share_msg) + "\n" + Cfg.RATE_URL)
                startActivity(Intent.createChooser(send, getString(R.string.share_app)))
                true
            }
        }

        override fun onResume() {
            super.onResume()
            Cfg.p(requireContext()).registerOnSharedPreferenceChangeListener(listener)
            refreshBattery()
        }
        override fun onPause() { super.onPause(); Cfg.p(requireContext()).unregisterOnSharedPreferenceChangeListener(listener) }
    }
}
