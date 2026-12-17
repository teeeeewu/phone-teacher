package com.taewoo.phoneteacher

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import com.taewoo.phoneteacher.data.AlertNotifier
import com.taewoo.phoneteacher.data.GoogleSignInHelper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.taewoo.phoneteacher.ui.inventory.InventoryScreen
import com.taewoo.phoneteacher.ui.login.LoginScreen
import com.taewoo.phoneteacher.ui.login.LoginViewModel
import com.taewoo.phoneteacher.ui.price.PriceScreen
import com.taewoo.phoneteacher.ui.stats.StatsScreen
import com.taewoo.phoneteacher.ui.theme.PhonteacherTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PhonteacherTheme {
                val vm: LoginViewModel = viewModel()
                val state by vm.state.collectAsState()   // 상태가 바뀌면 화면이 자동으로 다시 그려짐
                var tab by rememberSaveable { mutableIntStateOf(0) }   // 0 = 재고, 1 = 시세, 2 = 통계
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                val checkAlerts: () -> Unit = {
                    scope.launch { runCatching { AlertNotifier(context.applicationContext).checkAndNotify() } }
                }
                val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                    if (granted) checkAlerts()   // 방금 허락했으면 바로 확인
                }
                // 로그인될 때마다(앱 실행 포함) 한 번: 내 재고 기종 시세 하락 확인 → 폰 알림
                LaunchedEffect(state.uid) {
                    if (state.uid == null) return@LaunchedEffect
                    val needAsk = Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    if (needAsk) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) else checkAlerts()
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    bottomBar = {
                        if (state.isLoggedIn) NavigationBar {
                            NavigationBarItem(selected = tab == 0, onClick = { tab = 0 },
                                icon = { Text("📦") }, label = { Text("내 재고") })
                            NavigationBarItem(selected = tab == 1, onClick = { tab = 1 },
                                icon = { Text("📈") }, label = { Text("시세·추천") })
                            NavigationBarItem(selected = tab == 2, onClick = { tab = 2 },
                                icon = { Text("📊") }, label = { Text("통계") })
                        }
                    }
                ) { innerPadding ->
                    when {
                        !state.isLoggedIn -> LoginScreen(
                            state = state,
                            onEmailChange = vm::onEmailChange,
                            onPasswordChange = vm::onPasswordChange,
                            onSignIn = vm::signIn,
                            onSignUp = vm::signUp,
                            onGoogle = {
                                // 계정 선택 창은 Activity 컨텍스트가 필요해서 화면에서 helper를 만들어 넘김
                                val helper = GoogleSignInHelper(this@MainActivity)
                                vm.signInWithGoogle { helper.requestIdToken() }
                            },
                            modifier = Modifier.padding(innerPadding)
                        )
                        tab == 0 -> InventoryScreen(
                            uid = state.uid!!,
                            email = state.userEmail,
                            onSignOut = vm::signOut,
                            modifier = Modifier.padding(innerPadding)
                        )
                        tab == 1 -> PriceScreen(modifier = Modifier.padding(innerPadding))
                        else -> StatsScreen(uid = state.uid!!, modifier = Modifier.padding(innerPadding))
                    }
                }
            }
        }
    }
}
