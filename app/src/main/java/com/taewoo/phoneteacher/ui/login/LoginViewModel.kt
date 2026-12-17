package com.taewoo.phoneteacher.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.taewoo.phoneteacher.data.AuthRepository
import com.taewoo.phoneteacher.data.GoogleSignInHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// 화면에 보여줄 상태를 한 상자에 담음. 화면은 이것만 보고 그림
data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val isLoading: Boolean = false,      // true면 버튼 막고 로딩 표시
    val errorMessage: String? = null,    // null이 아니면 빨간 글씨로 표시
    val uid: String? = null,             // 로그인한 사용자 고유 ID (재고를 사용자별로 나눌 때 씀)
    val userEmail: String? = null
) {
    val isLoggedIn: Boolean get() = uid != null
}

class LoginViewModel(
    private val repo: AuthRepository = AuthRepository()
) : ViewModel() {

    // 처음 만들 때 이미 로그인돼 있으면 그 사용자로 시작 (자동 로그인)
    private val _state = MutableStateFlow(
        LoginUiState(uid = repo.currentUser?.uid, userEmail = repo.currentUser?.email)
    )
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    fun onEmailChange(value: String) = _state.update { it.copy(email = value, errorMessage = null) }
    fun onPasswordChange(value: String) = _state.update { it.copy(password = value, errorMessage = null) }

    fun signIn() = submit { email, pw -> repo.signIn(email, pw) }
    fun signUp() = submit { email, pw -> repo.signUp(email, pw) }

    /** 구글 로그인: 화면이 계정 선택 창에서 받은 토큰을 넘겨주면 Firebase 로그인 */
    fun signInWithGoogle(getIdToken: suspend () -> String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val user = repo.signInWithGoogle(getIdToken())
                _state.update { it.copy(isLoading = false, uid = user.uid, userEmail = user.email, password = "") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GoogleSignInHelper.SignInException) {
                _state.update { it.copy(isLoading = false, errorMessage = e.message) }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, errorMessage = toKoreanMessage(e)) }
            }
        }
    }

    fun signOut() {
        repo.signOut()
        _state.value = LoginUiState()
    }

    // 로그인·회원가입 공통 처리: 입력 확인 → 로딩 → 성공/실패 반영
    private fun submit(action: suspend (String, String) -> FirebaseUser) {
        val email = _state.value.email.trim()
        val pw = _state.value.password
        if (email.isBlank() || pw.isBlank()) {
            _state.update { it.copy(errorMessage = "이메일과 비밀번호를 입력해 주세요") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val user = action(email, pw)
                _state.update {
                    it.copy(isLoading = false, uid = user.uid, userEmail = user.email, password = "")
                }
            } catch (e: CancellationException) {
                throw e   // 화면이 닫혀서 취소된 건 에러가 아님
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, errorMessage = toKoreanMessage(e)) }
            }
        }
    }

    // Firebase 영어 에러 → 사용자가 알아듣는 한국어
    private fun toKoreanMessage(e: Exception): String = when (e) {
        is FirebaseAuthWeakPasswordException -> "비밀번호는 6자 이상이어야 해요"
        is FirebaseAuthUserCollisionException -> "이미 가입된 이메일이에요"
        is FirebaseAuthInvalidUserException -> "가입되지 않은 이메일이에요"
        is FirebaseAuthInvalidCredentialsException -> "이메일 형식이나 비밀번호가 맞지 않아요"
        else -> "문제가 생겼어요: ${e.localizedMessage}"
    }
}
