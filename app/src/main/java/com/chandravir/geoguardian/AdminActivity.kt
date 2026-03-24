package com.chandravir.geoguardian

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class AdminActivity : AppCompatActivity() {

    private lateinit var instituteText: TextView
    private lateinit var mobileText: TextView
    private lateinit var radiusText: TextView
    private lateinit var locationText: TextView
    private lateinit var editButton: Button
    private lateinit var logOutButton : Button
    private lateinit var loadingBar : CardView

    private val firestore = FirebaseFirestore.getInstance()
    private val docRef = firestore.collection("institute").document("admin_info")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin)

        instituteText = findViewById(R.id.instituteNameText)
        mobileText = findViewById(R.id.mobileNumberText)
        radiusText = findViewById(R.id.radiusText)
        locationText = findViewById(R.id.locationText)
        editButton = findViewById(R.id.editButton)
        loadingBar = findViewById(R.id.loadingBarAdmin)
        logOutButton = findViewById(R.id.logOutButton)

        loadingBar.visibility = View.VISIBLE

        loadAdminInfo()

        logOutButton.setOnClickListener {
            val sharedPref = getSharedPreferences("AdminPrefs", MODE_PRIVATE)
            sharedPref.edit().clear().apply()

            FirebaseAuth.getInstance().signOut()

            startActivity(Intent(this, LoginActivity::class.java))
            finish()

        }

        editButton.setOnClickListener {
            showEditDialog()
        }
    }

    private fun loadAdminInfo() {
        docRef.get().addOnSuccessListener { document ->
            if (document.exists()) {
                val institute = document.getString("instituteName") ?: "Not entered by admin"
                val mobile = document.getString("mobileNumber") ?: "Not entered by admin"
                val radius = document.getLong("radius")?.toString() ?: "Not entered by admin"
                val locationRaw = document.getString("location") ?: "Not entered by admin"

                instituteText.text = "Institute Name: $institute"
                mobileText.text = "Mobile Number: $mobile"
                radiusText.text = "Radius: $radius"

                loadingBar.visibility = View.GONE

                // Try to convert lat,lng to readable address
                if (locationRaw.contains(",")) {
                    val parts = locationRaw.split(",")
                    if (parts.size == 2) {
                        try {
                            val geocoder = android.location.Geocoder(this)
                            val addresses = geocoder.getFromLocation(parts[0].toDouble(), parts[1].toDouble(), 1)
                            if (!addresses.isNullOrEmpty()) {
                                val address = addresses[0]
                                val readableLocation = address.getAddressLine(0)
                                locationText.text = "Location: $readableLocation"
                            } else {
                                locationText.text = "Location: Not available"
                            }
                        } catch (e: Exception) {
                            locationText.text = "Location: Invalid coordinates"
                        }
                    } else {
                        locationText.text = "Location: Invalid format"
                    }
                } else {
                    locationText.text = "Location: $locationRaw"
                }
            } else{
                instituteText.text = "Institute Name: Not entered by admin"
                mobileText.text = "Mobile Number: Not entered by admin"
                radiusText.text = "Radius: Not entered by admin"
                locationText.text = "Location: Not entered by admin"
                loadingBar.visibility = View.GONE
            }
        }.addOnFailureListener {
            Toast.makeText(this, "Error loading data", Toast.LENGTH_SHORT).show()
            loadingBar.visibility = View.GONE
        }
    }


    private fun showEditDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_edit_admin, null)
        val nameInput = dialogView.findViewById<EditText>(R.id.editInstituteName)
        val mobileInput = dialogView.findViewById<EditText>(R.id.editMobileNumber)
        val radiusInput = dialogView.findViewById<EditText>(R.id.editRadius)
        val locationInput = dialogView.findViewById<EditText>(R.id.editLocation)
        val manualEditLayout = dialogView.findViewById<TextInputLayout>(R.id.editLocationLayout)
        val radioGroup = dialogView.findViewById<RadioGroup>(R.id.locationRadioGroup)
        val radioAuto = dialogView.findViewById<RadioButton>(R.id.radioAuto)
        val radioManual = dialogView.findViewById<RadioButton>(R.id.radioManual)

//        locationInput.visibility = View.GONE

        radioGroup.setOnCheckedChangeListener { _, checkedId ->
            manualEditLayout.visibility = if (checkedId == R.id.radioManual) View.VISIBLE else View.GONE
        }

        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        docRef.get().addOnSuccessListener { document ->
            if (document.exists()) {
                nameInput.setText(document.getString("instituteName") ?: "")
                mobileInput.setText(document.getString("mobileNumber") ?: "")
                radiusInput.setText(document.getLong("radius")?.toString() ?: "")
                locationInput.setText(document.getString("location") ?: "")

                val locationType = document.getString("locationType") ?: "auto"
                if (locationType == "manual") {
                    radioManual.isChecked = true
                    manualEditLayout.visibility = View.VISIBLE
                } else {
                    radioAuto.isChecked = true
                    manualEditLayout.visibility = View.GONE
                }
            }
        }

        AlertDialog.Builder(this)
            .setTitle("Edit Admin Info")
            .setView(dialogView)
            .setPositiveButton("Save") { _, _ ->
                val locationType = if (radioAuto.isChecked) "auto" else "manual"

                if (locationType == "auto") {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED) {

                        fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                            val latLng = loc?.let { "${it.latitude},${it.longitude}" } ?: "Not available"
                            saveAdminData(nameInput, mobileInput, radiusInput, latLng, locationType)
                        }
                    } else {
                        Toast.makeText(this, "Location permission not granted", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    val manualLocation = locationInput.text.toString()
                    saveAdminData(nameInput, mobileInput, radiusInput, manualLocation, locationType)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveAdminData(
        nameInput: EditText,
        mobileInput: EditText,
        radiusInput: EditText,
        location: String,
        locationType: String
    ) {
        val updatedData = hashMapOf(
            "instituteName" to nameInput.text.toString(),
            "mobileNumber" to mobileInput.text.toString(),
            "radius" to (radiusInput.text.toString().toIntOrNull() ?: 0),
            "location" to location,
            "locationType" to locationType,
//            "documentId" to "admin_info"
        )

        docRef.set(updatedData)
            .addOnSuccessListener {
                Toast.makeText(this, "Updated", Toast.LENGTH_SHORT).show()
                loadAdminInfo()
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to update", Toast.LENGTH_SHORT).show()
            }
    }
}
