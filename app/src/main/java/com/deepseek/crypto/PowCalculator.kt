package com.deepseek.crypto

/**
 * DeepSeekHashV1 proof-of-work solver backed by the native rscrypto library.
 * The class/method name matches the JNI symbol exported by librscrypto.so.
 */
object PowCalculator {

    init {
        System.loadLibrary("rscrypto")
    }

    private external fun nativeCalculateDeepSeekHashV1Pow(base: String, challenge: String, difficulty: Long): Long

    /** Returns the PoW nonce ("answer") for the given base/challenge/difficulty. */
    fun solve(base: String, challenge: String, difficulty: Long): Long =
        nativeCalculateDeepSeekHashV1Pow(base, challenge, difficulty)
}
