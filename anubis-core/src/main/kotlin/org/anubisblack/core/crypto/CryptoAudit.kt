package org.anubisblack.core.crypto

enum class Risk { ALTO, MEDIO }

data class Weakness(val id: String, val risk: Risk, val found: String, val advice: String)

/**
 * Auditoría criptográfica de TEXTO pegado (configuraciones, fragmentos de código, listados de suites).
 * Es una búsqueda de algoritmos y parámetros débiles conocidos, no un análisis de código:
 * no ve claves, no analiza flujos y puede dar falsos positivos/negativos.
 */
object CryptoAudit {
    private class Rule(val id: String, val risk: Risk, val regex: Regex, val advice: String)

    private val RULES = listOf(
        Rule("MD5", Risk.ALTO, Regex("\\bmd-?5\\b", RegexOption.IGNORE_CASE),
            "colisiones prácticas: para integridad usa SHA-256/SHA-3/BLAKE2; para contraseñas Argon2id, scrypt o bcrypt"),
        Rule("SHA-1", Risk.ALTO, Regex("\\bsha-?1\\b", RegexOption.IGNORE_CASE),
            "colisión demostrada (SHAttered, 2017): migra a SHA-256 o superior"),
        Rule("DES/3DES", Risk.ALTO, Regex("(?i:\\b(?:3des|triple-?des|desede|des-(?:cbc|ecb|cfb|ofb))\\b)|\\bDES\\b"),
            "bloque de 56/64 bits: usa AES-256-GCM o ChaCha20-Poly1305"),
        Rule("RC4", Risk.ALTO, Regex("\\b(rc4|arc4|arcfour)\\b", RegexOption.IGNORE_CASE),
            "sesgos estadísticos y ataques prácticos: prohibido en TLS (RFC 7465); usa AES-GCM o ChaCha20-Poly1305"),
        Rule("Modo ECB", Risk.ALTO, Regex("\\becb\\b", RegexOption.IGNORE_CASE),
            "ECB filtra patrones del texto en claro: usa un modo autenticado (GCM) con nonce único"),
        Rule("RSA débil", Risk.ALTO, Regex("rsa\\D{0,12}(?:512|768|1024)\\b|\\b(?:512|768|1024)\\D{0,6}rsa", RegexOption.IGNORE_CASE),
            "RSA por debajo de 2048 bits está roto o en el límite: usa 3072 bits o curvas (Ed25519/P-256)"),
        Rule("SSL/TLS antiguo", Risk.ALTO, Regex("\\b(?:sslv?[23]|tls ?v?1\\.[01])\\b", RegexOption.IGNORE_CASE),
            "protocolos obsoletos: exige TLS 1.2 como mínimo y preferentemente 1.3"),
        Rule("Aleatoriedad no criptográfica", Risk.MEDIO,
            Regex("\\bjava\\.util\\.Random\\b|\\bMath\\.random\\s*\\(|\\bnew Random\\s*\\(", RegexOption.IGNORE_CASE),
            "no es seguro para claves, nonces ni tokens: usa SecureRandom / CSPRNG del sistema"),
        Rule("Blowfish/IDEA", Risk.MEDIO, Regex("(?i:\\bblowfish\\b)|\\bIDEA\\b"),
            "bloque de 64 bits (ataques Sweet32): prefiere AES-256-GCM")
    )

    fun scan(text: String): List<Weakness> =
        RULES.mapNotNull { r ->
            r.regex.find(text)?.let { m -> Weakness(r.id, r.risk, m.value.trim(), r.advice) }
        }.sortedBy { it.risk }

    fun render(found: List<Weakness>): String =
        if (found.isEmpty()) {
            "sin algoritmos débiles conocidos en el texto (búsqueda por patrones: no equivale a una auditoría de código)"
        } else {
            found.joinToString("\n") { "[${it.risk}] ${it.id} («${it.found.take(40)}»): ${it.advice}" }
        }

    /** Orientación de migración post-cuántica (NIST FIPS 203/204/205, agosto de 2024). Informativa. */
    fun pqcAdvisory(): String = """
        MIGRACIÓN POST-CUÁNTICA (orientación)
        · RSA, DH, ECDH, ECDSA/EdDSA: rotos por el algoritmo de Shor en un ordenador cuántico suficientemente grande.
          Intercambio de claves → ML-KEM (FIPS 203, antes Kyber), ideal en modo HÍBRIDO con X25519 durante la transición.
          Firmas → ML-DSA (FIPS 204, antes Dilithium) o SLH-DSA (FIPS 205, basada en hash).
        · AES-128: Grover reduce su margen a ~64 bits → usa AES-256.
        · SHA-256 / SHA-3: se consideran seguros; no hay que migrarlos por esto.
        · Riesgo inmediato: "cosechar ahora, descifrar después" para datos de larga vida → prioriza el intercambio de claves.
        Pasos: 1) inventario de dónde se usa cripto asimétrica, 2) clasifica por vida útil del dato, 3) pilotos híbridos, 4) agilidad criptográfica (algoritmos configurables).
        Esto es una guía; esta app no migra nada por ti.
    """.trimIndent()
}
