package `is`.xyz.mpv.data

/**
 * 加密器接口（V2: 生产注入 KeystoreCrypto，测试注入 FakeEncryptor）
 * Keystore 不可用时抛 EncryptorUnavailableException，由调用方决定降级策略
 */
interface Encryptor {
    /** 加密成功返回 Base64(IV+ciphertext)；失败抛 EncryptorUnavailableException */
    fun encrypt(plain: String): String

    fun decrypt(cipherBase64: String): String
}

/** Keystore 不可用时抛出 */
class EncryptorUnavailableException(cause: Throwable) : Exception("Keystore unavailable", cause)
