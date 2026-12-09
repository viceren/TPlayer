package com.viceren.tplayer.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 凭据加解密（#2 完整：网络连接口令入库加密）。
 *
 * 设计要点：
 * - **密钥不出设备**：AES-256 密钥由 AndroidKeyStore 生成与保存，私钥不可导出；
 *   即使 Room 数据库文件被提取（root/备份），没有本机 Keystore 也无法解密。
 * - **AEAD**：AES/GCM/NoPadding，带完整性校验，密文被篡改会在解密时抛错而非
 *   静默返回垃圾明文。
 * - **每条独立 IV**：GCM 要求 IV 唯一，每次加密随机生成 12 字节并前置到密文，
 *   解密时取回。相同明文两次加密结果不同（不泄露"两条连接用的是同一口令"）。
 * - **可与明文共存**：密文带 [ENCRYPTED_PREFIX] 标记，便于一次性迁移时区分
 *   "已加密"与"遗留明文"，也避免对明文误解密。
 *
 * 线程安全：`Cipher` 实例每次调用新建（Keystore 操作不保证 Cipher 可重入）。
 */
object CredentialCrypto {
  private const val TAG = "CredentialCrypto"

  /** Keystore 中的密钥别名 */
  private const val KEY_ALIAS = "tplayer_network_credentials"

  /** 密文格式版本前缀：便于将来轮换算法时识别旧数据 */
  private const val ENCRYPTED_PREFIX = "enc:v1:"

  /** GCM 认证标签长度（位） */
  private const val GCM_TAG_LENGTH_BITS = 128

  /** GCM 推荐 nonce 长度（字节） */
  private const val GCM_IV_LENGTH_BYTES = 12

  private val keyStore: KeyStore by lazy {
    KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
  }

  /** 密钥不存在时（首次使用 / Keystore 被清）才生成；已存在则直接复用 */
  private val secretKey: SecretKey by lazy {
    (keyStore.getKey(KEY_ALIAS, null) as? SecretKey) ?: generateKey()
  }

  private fun generateKey(): SecretKey {
    val spec =
      KeyGenParameterSpec
        .Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        // 需要随机数源：Keystore 可用时由 StrongBox/TEE 提供
        .setRandomizedEncryptionRequired(true)
        .build()
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    generator.init(spec)
    return generator.generateKey()
  }

  /**
   * 加密明文口令。
   *
   * @return `enc:v1:<base64(iv + ciphertext)>`；输入为空串时原样返回空串
   *         （空口令没有保护价值，加密反而制造噪声）。Keystore 不可用等异常
   *         情况下返回 `null`——调用方必须处理，切勿静默回落为明文入库。
   */
  fun encrypt(plaintext: String): String? {
    if (plaintext.isEmpty()) return plaintext
    return try {
      val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, secretKey)
      val iv = cipher.iv
      val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
      // 布局：prefix | iv | ciphertext(含 tag)
      val payload = Base64.encodeToString(iv + ciphertext, Base64.NO_WRAP)
      "$ENCRYPTED_PREFIX$payload"
    } catch (e: Exception) {
      Log.e(TAG, "encrypt failed (Keystore unavailable?)", e)
      null
    }
  }

  /**
   * 解密口令。
   *
   * @return 明文。若输入不是 [ENCRYPTED_PREFIX] 开头（一次性迁移前的遗留明文），
   *         原样返回——由调用方决定是否重新加密入库；解密失败返回 `null`。
   */
  fun decrypt(stored: String): String? {
    if (stored.isEmpty()) return stored
    if (!stored.startsWith(ENCRYPTED_PREFIX)) return stored // 遗留明文
    return try {
      val payload = Base64.decode(stored.removePrefix(ENCRYPTED_PREFIX), Base64.NO_WRAP)
      val iv = payload.copyOfRange(0, GCM_IV_LENGTH_BYTES)
      val ciphertext = payload.copyOfRange(GCM_IV_LENGTH_BYTES, payload.size)
      val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
      String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    } catch (e: Exception) {
      Log.e(TAG, "decrypt failed (wrong key or corrupted ciphertext)", e)
      null
    }
  }

  /** 该值是否已是本实现加密的密文（用于一次性迁移甄别） */
  fun isEncrypted(stored: String): Boolean = stored.startsWith(ENCRYPTED_PREFIX)

  private const val GCM_TRANSFORMATION = "AES/GCM/NoPadding"

  /**
   * 供日志/诊断：Keystore 是否**可用**。
   *
   * 注意这是"能力探测"而非"密钥已存在"——首次调用时密钥尚未生成，
   * [keyStore.containsAlias] 会返回 false。实现上通过一次真正可用的
   * 对称操作探测（取当前密钥做一次空加密封装），不写入、不改变状态。
   */
  fun isKeyAvailable(): Boolean =
    runCatching {
      // 触发惰性生成（若尚未创建）并确认可取出
      secretKey.also { key -> Cipher.getInstance(GCM_TRANSFORMATION).init(Cipher.ENCRYPT_MODE, key) }
      true
    }.getOrDefault(false)
}