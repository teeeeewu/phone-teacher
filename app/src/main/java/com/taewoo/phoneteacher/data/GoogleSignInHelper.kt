package com.taewoo.phoneteacher.data

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * 구글 계정 선택 창(Credential Manager)을 띄워 ID 토큰을 받음
 * default_web_client_id 는 google-services.json에 구글 로그인 설정이 있어야 자동 생성됨
 * → 없으면 빌드는 되고, 버튼을 눌렀을 때 설정 안내 문구를 보여줌
 */
class GoogleSignInHelper(private val activityContext: Context) {

    class SignInException(message: String) : Exception(message)

    suspend fun requestIdToken(): String {
        val resId = activityContext.resources.getIdentifier("default_web_client_id", "string", activityContext.packageName)
        if (resId == 0) throw SignInException("구글 로그인 준비 전이에요 (Firebase 콘솔에서 Google 로그인 사용 설정 필요)")

        val option = GetSignInWithGoogleOption.Builder(activityContext.getString(resId)).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = try {
            CredentialManager.create(activityContext).getCredential(activityContext, request).credential
        } catch (e: GetCredentialCancellationException) {
            throw SignInException("구글 로그인을 취소했어요")
        } catch (e: NoCredentialException) {
            throw SignInException("이 기기에 구글 계정이 없어요")
        }
        if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return GoogleIdTokenCredential.createFrom(credential.data).idToken
        }
        throw SignInException("구글 계정 정보를 받지 못했어요")
    }
}
