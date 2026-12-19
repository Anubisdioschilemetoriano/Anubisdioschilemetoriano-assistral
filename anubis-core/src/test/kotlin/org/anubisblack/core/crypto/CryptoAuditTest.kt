package org.anubisblack.core.crypto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CryptoAuditTest {
    private fun ids(text: String) = CryptoAudit.scan(text).map { it.id }.toSet()

    @Test fun detectaCadaAlgoritmoDebil() {
        assertEquals(setOf("MD5"), ids("MessageDigest.getInstance(\"MD5\")"))
        assertEquals(setOf("SHA-1"), ids("usa SHA-1 para firmar"))
        assertEquals(setOf("SHA-1"), ids("sha1"))
        assertEquals(setOf("DES/3DES"), ids("Cipher.getInstance(\"DES/CBC/PKCS5Padding\")"))
        assertEquals(setOf("DES/3DES"), ids("TripleDES y 3DES"))
        assertEquals(setOf("RC4"), ids("cipher=RC4"))
        assertEquals(setOf("Modo ECB"), ids("AES/ECB/PKCS5Padding"))
        assertEquals(setOf("RSA débil"), ids("RSA-1024"))
        assertEquals(setOf("RSA débil"), ids("clave de 1024 bits RSA"))
        assertEquals(setOf("SSL/TLS antiguo"), ids("protocols=SSLv3, TLSv1.0"))
        assertEquals(setOf("SSL/TLS antiguo"), ids("TLS 1.1"))
        assertEquals(setOf("Aleatoriedad no criptográfica"), ids("val r = java.util.Random()"))
        assertEquals(setOf("Aleatoriedad no criptográfica"), ids("x = Math.random()"))
        assertEquals(setOf("Blowfish/IDEA"), ids("Blowfish"))
    }

    @Test fun noMarcaLoSeguroNiPalabrasComunes() {
        assertEquals(emptySet(), ids("AES-256-GCM, SHA-256, SHA-3, ChaCha20-Poly1305, RSA 3072, RSA-2048, TLS 1.3, TLSv1.2, Ed25519"))
        assertEquals(emptySet(), ids("la descripción y los detalles; es una buena idea; Ciudad des Moines"))
        assertEquals(emptySet(), ids("java.security.SecureRandom y new SecureRandom()"))
        assertEquals(emptySet(), ids("SHA1PRNG"), "SHA1PRNG no es SHA-1 como hash: fuera del alcance de la regla")
    }

    @Test fun ordenaAltoAntesQueMedio() {
        val r = CryptoAudit.scan("Math.random() con MD5")
        assertEquals(listOf(Risk.ALTO, Risk.MEDIO), r.map { it.risk })
    }

    @Test fun renderizaConConsejoYDeclaraLimitesCuandoNoHayHallazgos() {
        val out = CryptoAudit.render(CryptoAudit.scan("MD5"))
        assertTrue(out.startsWith("[ALTO] MD5") && out.contains("SHA-256"))
        assertTrue(CryptoAudit.render(emptyList()).contains("no equivale a una auditoría"))
    }

    @Test fun guiaPostCuanticaNombraLosEstandares() {
        val t = CryptoAudit.pqcAdvisory()
        for (k in listOf("ML-KEM", "FIPS 203", "ML-DSA", "FIPS 204", "SLH-DSA", "FIPS 205", "AES-256", "HÍBRIDO")) assertTrue(t.contains(k), "falta $k")
    }
}
