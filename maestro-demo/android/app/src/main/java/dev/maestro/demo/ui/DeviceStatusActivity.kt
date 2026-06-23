package dev.maestro.demo.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R

class DeviceStatusActivity : BaseCapabilityActivity() {

    companion object {
        private const val REQ_FINE_LOCATION = 1001
    }

    private lateinit var orientView: TextView
    private lateinit var locView: TextView
    private lateinit var permView: TextView
    private lateinit var airView: TextView
    private lateinit var proxyView: TextView

    private var locationManager: LocationManager? = null

    // Fix 2: activity-level lastRotation so onReset() can reset it.
    // Poll USER_ROTATION every 200 ms so the label updates promptly even on OEM ROMs
    // (HyperOS/Android 16) where onConfigurationChanged fires late or not at all.
    private var lastRotation = -1
    private val orientHandler = Handler(Looper.getMainLooper())
    private val orientPoller = object : Runnable {
        override fun run() {
            val rot = Settings.System.getInt(contentResolver, Settings.System.USER_ROTATION, 0)
            if (rot != lastRotation) {
                lastRotation = rot
                val isLandscape = (rot == 1 || rot == 3)
                orientView.text = if (isLandscape) "Orientation: landscape" else "Orientation: portrait"
            }
            orientHandler.postDelayed(this, 200)
        }
    }

    private val airplaneModeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_AIRPLANE_MODE_CHANGED) {
                updateAirplaneMode()
            }
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            locView.text = "Location: %.4f, %.4f".format(location.latitude, location.longitude)
        }
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val v = setContentArea(R.layout.cap_device)
        orientView = v.findViewById(R.id.orient__state)
        locView = v.findViewById(R.id.loc__state)
        permView = v.findViewById(R.id.perm__state)
        airView = v.findViewById(R.id.air__state)
        proxyView = v.findViewById(R.id.proxy__state)

        initAllStates()
        orientHandler.post(orientPoller)
        registerAirplaneReceiver()
        startLocationUpdates()
    }

    private fun initAllStates() {
        updateOrientation()
        updateLocation()
        updatePermissions()
        updateAirplaneMode()
        updateProxy()
    }

    private fun updateOrientation() {
        val rot = Settings.System.getInt(contentResolver, Settings.System.USER_ROTATION, 0)
        val isLandscape = (rot == 1 || rot == 3)
        orientView.text = if (isLandscape) "Orientation: landscape" else "Orientation: portrait"
    }

    private fun updateLocation() {
        val hasPerm = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            locView.text = "Location: no permission"
        } else {
            locView.text = "Location: —"
        }
    }

    private fun updatePermissions() {
        val hasFine = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        permView.text = if (hasFine) {
            "Permissions: FINE_LOCATION granted"
        } else {
            "Permissions: FINE_LOCATION not granted"
        }
    }

    private fun updateAirplaneMode() {
        val isOn = Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        airView.text = if (isOn) "AirplaneMode: ON" else "AirplaneMode: OFF"
    }

    private fun updateProxy() {
        val proxyVal = Settings.Global.getString(contentResolver, Settings.Global.HTTP_PROXY)
        proxyView.text = if (!proxyVal.isNullOrBlank()) {
            "Proxy: $proxyVal"
        } else {
            "Proxy: none"
        }
    }

    private fun registerAirplaneReceiver() {
        val filter = IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED)
        registerReceiver(airplaneModeReceiver, filter)
    }

    private fun startLocationUpdates() {
        val hasPerm = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                REQ_FINE_LOCATION
            )
            return
        }
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        // Register on GPS_PROVIDER first; also register NETWORK_PROVIDER so Maestro's
        // mock location injection (which may arrive on either provider) is received.
        try {
            locationManager?.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                0L,
                0f,
                locationListener
            )
        } catch (e: Exception) { /* GPS not available on this device/config */ }
        try {
            locationManager?.requestLocationUpdates(
                LocationManager.NETWORK_PROVIDER,
                0L,
                0f,
                locationListener
            )
        } catch (e: Exception) { /* NETWORK provider not available */ }
        // Also register on any other enabled providers (covers passive/fused mocks)
        try {
            locationManager?.allProviders?.forEach { provider ->
                if (provider != LocationManager.GPS_PROVIDER &&
                    provider != LocationManager.NETWORK_PROVIDER &&
                    locationManager?.isProviderEnabled(provider) == true) {
                    try {
                        locationManager?.requestLocationUpdates(provider, 0L, 0f, locationListener)
                    } catch (e: Exception) { /* skip */ }
                }
            }
        } catch (e: Exception) { /* ignore */ }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_FINE_LOCATION) {
            updatePermissions()
            updateLocation()
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startLocationUpdates()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateOrientation()
    }

    override fun onReset() {
        lastRotation = -1   // Fix 2: force re-emit on next poll cycle
        initAllStates()
    }

    override fun onDestroy() {
        orientHandler.removeCallbacks(orientPoller)
        try {
            unregisterReceiver(airplaneModeReceiver)
        } catch (e: Exception) { /* already unregistered */ }
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (e: Exception) { /* ignore */ }
        super.onDestroy()
    }
}
