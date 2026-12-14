package ca.saboor.larpdot.starlink

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.*

internal const val LOCAL_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
internal fun Context.canReadDish() = Build.VERSION.SDK_INT < 37 || checkSelfPermission(LOCAL_PERMISSION) == PackageManager.PERMISSION_GRANTED
internal fun Context.providerPrefs() = getSharedPreferences("dish", Context.MODE_PRIVATE)

class SetupActivity : Activity() {
    private lateinit var toggle: Switch
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val space = (20 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(space, space, space, space)
        }
        column.addView(TextView(this).apply {
            setText(R.string.setup_summary)
            textSize = 17f
        })
        toggle = Switch(this).apply {
            setText(R.string.enable_dish)
            setOnClickListener {
                if (isChecked && !canReadDish()) {
                    isChecked = false
                    requestPermissions(arrayOf(LOCAL_PERMISSION), 1)
                } else providerPrefs().edit().putBoolean("enabled", isChecked).apply()
            }
        }
        column.addView(toggle)
        setContentView(column)
    }
    override fun onResume() {
        super.onResume()
        toggle.isChecked = canReadDish() && providerPrefs().getBoolean("enabled", false)
    }
    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 1) {
            toggle.isChecked = canReadDish()
            providerPrefs().edit().putBoolean("enabled", toggle.isChecked).apply()
        }
    }
}
