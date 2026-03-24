package com.chandravir.geoguardian

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.chandravir.geoguardian.databinding.ActivityLoginBinding

class LoginActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var binding: ActivityLoginBinding
    private lateinit var firestore: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Inflate the binding object for the layout
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Initialize FirebaseAuth and Firestore
        auth = FirebaseAuth.getInstance()
        firestore = FirebaseFirestore.getInstance()

        // Check shared preferences first
        val sharedPref = getSharedPreferences("AdminPrefs", MODE_PRIVATE)
        val isLoggedIn = sharedPref.getBoolean("isLoggedIn", false)
        val userRole = sharedPref.getString("userRole", "")

        if (isLoggedIn) {
            if (userRole == "admin") {
                startActivity(Intent(this, AdminActivity::class.java))
            } else {
                startActivity(Intent(this, MainActivity::class.java))
            }
            finish() // Don't show login again
            return
        }




        // Show login fields based on role selection
//        binding.roleRadioGroup.setOnCheckedChangeListener { _, checkedId ->
//            if (checkedId == R.id.studentRadioButton || checkedId == R.id.adminRadioButton) {
//                binding.emailEditText.visibility = android.view.View.VISIBLE
//                binding.passwordEditText.visibility = android.view.View.VISIBLE
//                binding.loginButton.visibility = android.view.View.VISIBLE
//            }
//        }

        binding.txtSignUp.setOnClickListener {
            val intent = Intent(this, SignupActivity::class.java)
            startActivity(intent)
        }

        // Handle login button click
        binding.loginButton.setOnClickListener {

            binding.loadingBar.visibility = View.VISIBLE

            val email = binding.emailEditText.text.toString().trim()
            val password = binding.passwordEditText.text.toString().trim()

            if (email.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Please fill in all fields", Toast.LENGTH_SHORT).show()
                binding.loadingBar.visibility = View.GONE
                return@setOnClickListener
            }

            // Sign in user
            auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener {

                    // After successful login, check user role from Firestore
                    val currentUser = auth.currentUser
                    if (currentUser != null) {
                        // Check user role in Firestore
                        firestore.collection("users").document(currentUser.uid)
                            .get()
                            .addOnSuccessListener { document ->

                                if (document.exists()) {
                                    val userRole = document.getString("role")

                                    // Save login state
                                    sharedPref.edit()
                                        .putBoolean("isLoggedIn", true)
                                        .putString("userRole", userRole)
                                        .apply()


                                    if (userRole == "admin") {
                                        // Navigate to AdminActivity if user is admin
                                        binding.loadingBar.visibility = View.GONE
                                        val intent = Intent(this, AdminActivity::class.java)
                                        startActivity(intent)
                                    } else {
                                        // Navigate to StudentActivity if user is a student
                                        binding.loadingBar.visibility = View.GONE
                                        val intent = Intent(this, MainActivity::class.java)
                                        startActivity(intent)
                                    }
                                    finish()
                                } else {
                                    binding.loadingBar.visibility = View.GONE
                                    Toast.makeText(this, "User role not found in database", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .addOnFailureListener {
                                binding.loadingBar.visibility = View.GONE
                                Toast.makeText(this, "Failed to retrieve user role: ${it.message}", Toast.LENGTH_SHORT).show()
                            }
                    }
                }
                .addOnFailureListener {
                    binding.loadingBar.visibility = View.GONE
                    Toast.makeText(this, "Login failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }
}
