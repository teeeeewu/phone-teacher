package com.taewoo.phoneteacher.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await

/**
 * 로그인 담당 (Repository 계층)
 * 화면·ViewModel은 Firebase를 직접 모르고 이 클래스만 부름 → 나중에 로그인 방식을 바꿔도 여기만 고치면 됨
 */
class AuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    // 지금 로그인돼 있는 사용자 (없으면 null). 앱을 껐다 켜도 Firebase가 기억함
    val currentUser: FirebaseUser?
        get() = auth.currentUser

    // 회원가입: 성공하면 바로 로그인 상태가 됨
    suspend fun signUp(email: String, password: String): FirebaseUser =
        auth.createUserWithEmailAndPassword(email, password).await().user!!

    // 로그인
    suspend fun signIn(email: String, password: String): FirebaseUser =
        auth.signInWithEmailAndPassword(email, password).await().user!!

    // 구글 로그인: 구글이 준 ID 토큰으로 Firebase 계정 로그인 (처음이면 자동 가입)
    suspend fun signInWithGoogle(idToken: String): FirebaseUser =
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await().user!!

    fun signOut() = auth.signOut()
}
