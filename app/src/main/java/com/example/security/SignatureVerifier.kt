package com.example.security

import android.util.Base64
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Verifies the digital signature of update metadata with an ECDSA P-256 or RSA public key
 * embedded in the app (DER SubjectPublicKeyInfo, Base64).
 *
 * The private signing key never leaves GitHub Secrets / the release keystore, so a compromised
 * download server alone cannot forge valid metadata.
 */
object SignatureVerifier {
    private data class Algorithm(val keyFactory: String, val signatureName: String)

    private val ALGORITHMS = listOf(
        Algorithm("EC", "SHA256withECDSA"),
        Algorithm("RSA", "SHA256withRSA"),
    )

    fun verify(payload: ByteArray, signatureBase64: String, publicKeyDerBase64: String): Boolean {
        if (payload.isEmpty() || signatureBase64.isBlank() || publicKeyDerBase64.isBlank()) return false
        val signatureBytes = decodeBase64(signatureBase64) ?: return false
        val keyBytes = decodeBase64(publicKeyDerBase64) ?: return false
        if (signatureBytes.isEmpty() || keyBytes.isEmpty()) return false
        val keySpec = X509EncodedKeySpec(keyBytes)
        for (algorithm in ALGORITHMS) {
            try {
                val key = KeyFactory.getInstance(algorithm.keyFactory).generatePublic(keySpec)
                val verifier = Signature.getInstance(algorithm.signatureName)
                verifier.initVerify(key)
                verifier.update(payload)
                if (verifier.verify(signatureBytes)) return true
            } catch (_: Exception) {
                // Try the next key algorithm.
            }
        }
        return false
    }

    private fun decodeBase64(value: String): ByteArray? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        return try {
            Base64.decode(trimmed, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
