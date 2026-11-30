package com.dendentel.app.security

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal

/**
 * 実発信の前の本人確認（機能スイッチ「指紋・顔認証」がオンのとき）。Android 11（API 30）以降。
 * 指紋・顔のほか、画面ロックの PIN・パターン・パスワードでも確認できる（生体が未登録の端末向け）。
 * 参考：[BiometricPrompt](https://developer.android.com/reference/android/hardware/biometrics/BiometricPrompt)（確認日 2026-11-30）
 */
object BiometricGate {
    private const val AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun supported(): Boolean = Build.VERSION.SDK_INT >= 30

    /** 使えるか（未対応・未登録なら理由を返す）。 */
    fun availability(context: Context): String? {
        if (!supported()) return "この Android（11 未満）では使えません"
        val bm = context.getSystemService(BiometricManager::class.java) ?: return "この端末では使えません"
        return when (bm.canAuthenticate(AUTHENTICATORS)) {
            BiometricManager.BIOMETRIC_SUCCESS -> null
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "指紋・顔・画面ロックが登録されていません"
            else -> "この端末では使えません"
        }
    }

    fun authenticate(context: Context, title: String, onResult: (Boolean, String?) -> Unit) {
        if (!supported()) { onResult(false, availability(context)); return }
        val prompt = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle("本人確認のあと、自動発信を開始します")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        prompt.authenticate(
            CancellationSignal(),
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onResult(true, null)
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = onResult(false, errString?.toString())
            },
        )
    }
}
