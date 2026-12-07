package com.taewoo.phoneteacher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.taewoo.phoneteacher.ui.inventory.InventoryScreen
import com.taewoo.phoneteacher.ui.login.LoginScreen
import com.taewoo.phoneteacher.ui.login.LoginViewModel
import com.taewoo.phoneteacher.ui.theme.PhonteacherTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PhonteacherTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    val vm: LoginViewModel = viewModel()
                    val state by vm.state.collectAsState()   // 상태가 바뀌면 화면이 자동으로 다시 그려짐

                    if (state.isLoggedIn) {   // 로그인돼 있으면 재고 화면, 아니면 로그인 화면
                        InventoryScreen(
                            uid = state.uid!!,
                            email = state.userEmail,
                            onSignOut = vm::signOut,
                            modifier = Modifier.padding(innerPadding)
                        )
                    } else {
                        LoginScreen(
                            state = state,
                            onEmailChange = vm::onEmailChange,
                            onPasswordChange = vm::onPasswordChange,
                            onSignIn = vm::signIn,
                            onSignUp = vm::signUp,
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }
    }
}
