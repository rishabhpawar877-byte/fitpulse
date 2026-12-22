package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AiCoachRepository
import com.example.data.FitnessRepository
import com.example.ui.AuthScreen
import com.example.ui.MainScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.FitnessViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    val context = LocalContext.current
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        val uid = currentUser?.uid
        if (uid.isNullOrBlank()) {
            AuthScreen(
                onSignedIn = {
                    currentUser = Firebase.auth.currentUser
                }
            )
        } else {
            key(uid) {
                val fitnessViewModel: FitnessViewModel = viewModel(
                    key = uid,
                    factory = viewModelFactory {
                        initializer {
                            FitnessViewModel(
                                fitnessRepository = FitnessRepository(context.applicationContext),
                                aiCoachRepository = AiCoachRepository(),
                                userId = uid
                            )
                        }
                    }
                )
                MainScreen(
                    viewModel = fitnessViewModel,
                    onSignedOut = {
                        currentUser = Firebase.auth.currentUser
                    }
                )
            }
        }
    }
}
