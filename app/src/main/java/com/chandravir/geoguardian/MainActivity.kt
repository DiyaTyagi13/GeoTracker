package com.chandravir.geoguardian

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.telephony.SmsManager
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.Circle
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestore
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.log

class MainActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var mMap: GoogleMap
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private var adminLat = 0.0
    private var adminLng = 0.0
    private var radiusInMeters = 100.0

    private var adminPhoneNumber: String = ""
    private var lastSMSTime: Long = 0


    private lateinit var distanceText: TextView
    private lateinit var statusText: TextView
    private lateinit var logOut : FloatingActionButton

    private lateinit var txtInstituteName: TextView
    private lateinit var txtName: TextView
    private val db = FirebaseFirestore.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        distanceText = findViewById(R.id.distanceText)
        statusText = findViewById(R.id.statusText)

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        checkPermissions()

        autoFetchDetails()
        fetchDetails()

        logOut = findViewById(R.id.logout)

        val sharedPref = getSharedPreferences("AdminPrefs", MODE_PRIVATE)
        val institute = sharedPref.getString("instituteName", "N/A")
        val mobile = sharedPref.getString("mobileNumber", "N/A")
        val radius = sharedPref.getString("radius", "N/A")
        val location = sharedPref.getString("location", "N/A")



        adminPhoneNumber = mobile ?: ""


        logOut.setOnClickListener {
            val sharedPref = getSharedPreferences("AdminPrefs", MODE_PRIVATE)
            sharedPref.edit().clear().apply()

            FirebaseAuth.getInstance().signOut()

            val intent = Intent(this, LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }




        val mapFragment = supportFragmentManager
            .findFragmentById(R.id.mapFragment) as SupportMapFragment
        mapFragment.getMapAsync(this)
    }

    private fun checkPermissions() {
        val permissions = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.SEND_SMS
        )
        if (!permissions.all {
                ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
            }) {
            ActivityCompat.requestPermissions(this, permissions, 101)
        }
    }

    override fun onMapReady(googleMap: GoogleMap) {
        mMap = googleMap
        fetchAdminDataAndDraw()
    }

    private fun fetchAdminDataAndDraw() {
        Firebase.firestore.collection("institute").document("admin_info").get()
            .addOnSuccessListener { doc ->
                val location = doc.getString("location") ?: return@addOnSuccessListener
                val radius = doc.getLong("radius") ?: 100
                radiusInMeters = radius.toDouble()

                val latLng = location.split(",")
                adminLat = latLng[0].trim().toDouble()
                adminLng = latLng[1].trim().toDouble()

                val adminLatLng = LatLng(adminLat, adminLng)

                mMap.addMarker(MarkerOptions().position(adminLatLng).title("Institute's Location"))
                mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(adminLatLng, 15f))

                mMap.addCircle(
                    CircleOptions()
                        .center(adminLatLng)
                        .radius(radiusInMeters)
                        .strokeColor(Color.RED)
                        .fillColor(0x22FF0000)
                        .strokeWidth(2f)
                )

                getUserLocationAndUpdateUI()
            }
    }

    private fun getUserLocationAndUpdateUI() {
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            // TODO: Consider calling
            //    ActivityCompat#requestPermissions
            // here to request the missing permissions, and then overriding
            //   public void onRequestPermissionsResult(int requestCode, String[] permissions,
            //                                          int[] grantResults)
            // to handle the case where the user grants the permission. See the documentation
            // for ActivityCompat#requestPermissions for more details.
            return
        }
        fusedLocationClient.lastLocation
            .addOnSuccessListener { location ->
                location?.let {
                    val userLat = it.latitude
                    val userLng = it.longitude
                    val userLatLng = LatLng(userLat, userLng)

                    mMap.addMarker(
                        MarkerOptions().position(userLatLng).title("You are here")
                            .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
                    )

                    val distance = calculateDistance(adminLat, adminLng, userLat, userLng)
                    distanceText.text = "Distance: %.2f meters".format(distance)

                    if (distance > radiusInMeters) {
                        statusText.text = "Status: OUTSIDE zone"

                        val currentTime = System.currentTimeMillis()
                        if (currentTime - lastSMSTime >= TimeUnit.MINUTES.toMillis(10)) {
                            val smsBody = "Alert: User left zone. Location: https://maps.google.com/?q=$userLat,$userLng"
                            sendSMS(adminPhoneNumber, smsBody)
                            lastSMSTime = currentTime
                        }
                    } else {
                        statusText.text = "Status: INSIDE zone"
                    }

                }
            }
    }

    private fun calculateDistance(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Float {
        val results = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, results)
        return results[0]
    }

    private fun sendSMS(phone: String, message: String) {
        try {
            val smsManager = SmsManager.getDefault()
            smsManager.sendTextMessage(phone, null, message, null, null)
            Toast.makeText(this, "SMS sent", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "SMS failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun autoFetchDetails() {

        txtInstituteName = findViewById(R.id.txtInstituteName)

        val sharedPref = getSharedPreferences("AdminPrefs", MODE_PRIVATE)

        Firebase.firestore.collection("institute").document("admin_info").get().addOnSuccessListener { document ->
            if (document.exists()) {
                val institute = document.getString("instituteName") ?: "Not entered by admin"
                val mobile = document.getString("mobileNumber") ?: "Not entered by admin"
                val radius = document.getLong("radius")?.toString() ?: "Not entered by admin"
                val locationRaw = document.getString("location") ?: "Not entered by admin"

                txtInstituteName.text = "Institute :- ${institute}"

                // Save to SharedPreferences
                with(sharedPref.edit()) {
                    putString("instituteName", institute)
                    putString("mobileNumber", mobile)
                    putString("radius", radius)
                    putString("location", locationRaw)
                    apply()
                }

                Log.d("users", "$institute , $mobile , $radius, $locationRaw")
            }
        }.addOnFailureListener {
            Toast.makeText(this, "Error loading data", Toast.LENGTH_SHORT).show()
        }
    }

    private fun fetchDetails(){

        txtName = findViewById(R.id.txtName)
        val uid = Firebase.auth.currentUser!!.uid

        db.collection("users").document(uid )
            .get()
            .addOnSuccessListener { document ->
                if (document != null && document.exists()) {
                    val name = document.getString("name")
                    txtName.text = "Name :- ${name ?: "Not Available"}"

                } else {
                    txtName.text = "Name :- Not Found"
                }
            }
            .addOnFailureListener { e ->
                txtInstituteName.text = "Institute :- Error"
                e.printStackTrace()
            }



    }

}





