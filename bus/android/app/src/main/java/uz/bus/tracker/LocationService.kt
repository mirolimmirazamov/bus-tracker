package uz.bus.tracker

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.*
import android.os.*
import org.json.JSONObject
import java.util.concurrent.Executors

class LocationService : Service(), LocationListener {
    private val ex = Executors.newSingleThreadExecutor()
    private var routeId = 0
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        Api.init(this)   // servis qayta ishga tushsa ham token yo'qolmasin
        routeId = i?.getIntExtra("route_id", 0) ?: 0
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("gps", "GPS", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "gps").setContentTitle("Smena davom etmoqda")
            .setContentText("Joylashuv yuborilmoqda").setSmallIcon(android.R.drawable.ic_menu_mylocation).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(1, n)
        try {
            getSystemService(LocationManager::class.java)
                .requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000, 0f, this)
        } catch (e: SecurityException) { stopSelf() }
        return START_STICKY
    }

    override fun onLocationChanged(l: Location) {
        ex.execute {
            runCatching {
                Api.call("POST", "/driver/location", JSONObject().put("route_id", routeId)
                    .put("lat", l.latitude).put("lon", l.longitude)
                    .put("speed", l.speed.toDouble()).put("heading", l.bearing.toDouble()))
            }
        }
    }
    @Deprecated("eski Android uchun") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}

    override fun onDestroy() {
        getSystemService(LocationManager::class.java).removeUpdates(this)
        ex.execute { runCatching { Api.call("POST", "/driver/stop") } }
        ex.shutdown(); super.onDestroy()
    }
}
