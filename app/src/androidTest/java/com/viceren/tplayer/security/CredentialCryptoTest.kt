package com.viceren.tplayer.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 凭据加解密真机测试（#2 完整）。
 *
 * 只能在 androidTest 跑：AndroidKeyStore 是真机/模拟器特有的密钥存储，
 * JVM 单测里 Cipher.getInstance("AES/GCM/NoPadding", "AndroidKeyStore") 不可用。
 *
 * 覆盖重点：
 * - 往返一致（encrypt → decrypt）
 * - **同一明文两次加密结果不同**（IV 随机，不泄露"两条连接同口令"）
 * - 密文带前缀标记，可甄别遗留明文（一次性迁移的依据）
 * - 空串原样（不制造无意义密文）
 * - 篡改密文 → 解密失败而非静默返回垃圾（AEAD 完整性）
 * - 非本前缀内容按明文处理（迁移窗口期的兼容）
 *
 * 运行：`./gradlew connectedStandardDebugAndroidTest`
 */
@RunWith(AndroidJUnit4::class)
class CredentialCryptoTest {
  @Before
  fun setUp() {
    // 首次运行时密钥会在惰性访问中生成，因此这一步同时也验证了"生成路径可用"。
    // 注意：不要把 isKeyAvailable() 断言成"密钥已存在"——那在干净设备上恒 false。
    assertTrue("Keystore key should be usable", CredentialCrypto.isKeyAvailable())
  }

  @Test
  fun encryptThenDecrypt_roundTrips() {
    val plaintext = "P@ssw0rd-测试-🔐"

    val cipher = CredentialCrypto.encrypt(plaintext)
    assertTrue("ciphertext should carry prefix", CredentialCrypto.isEncrypted(cipher!!))

    val decrypted = CredentialCrypto.decrypt(cipher)
    assertEquals(plaintext, decrypted)
  }

  @Test
  fun encrypt_isRandomizedPerCall() {
    val plaintext = "same-password"

    val first = CredentialCrypto.encrypt(plaintext)!!
    val second = CredentialCrypto.encrypt(plaintext)!!

    assertNotEquals("GCM IV must differ between calls", first, second)
    // 但两者都必须能解回同一明文
    assertEquals(plaintext, CredentialCrypto.decrypt(first))
    assertEquals(plaintext, CredentialCrypto.decrypt(second))
  }

  @Test
  fun emptyPassword_isStoredAsIs() {
    assertEquals("", CredentialCrypto.encrypt(""))
    assertEquals("", CredentialCrypto.decrypt(""))
    assertFalse(CredentialCrypto.isEncrypted(""))
  }

  @Test
  fun plaintext_isRecognizedAsNotEncrypted() {
    assertFalse(CredentialCrypto.isEncrypted("legacy-plaintext"))
  }

  @Test
  fun tamperedCiphertext_failsInsteadOfReturningGarbage() {
    val cipher = CredentialCrypto.encrypt("secret")!!
    val tampered = cipher.dropLast(4) + "AAAA"

    // AEAD 完整性校验：篡改必须导致解密失败（null），绝不能返回垃圾明文
    assertNull(CredentialCrypto.decrypt(tampered))
  }

  @Test
  fun decrypt_ofUnprefixedValue_treatedAsPlaintext() {
    // 迁移窗口期：库里可能还有未加密的旧值，读路径不能崩
    assertEquals("legacy", CredentialCrypto.decrypt("legacy"))
  }

  @Test
  fun longAndUnicodePasswords_roundTrip() {
    val passwords =
      listOf(
        "a",
        " ".repeat(64),
        "中文口令测试",
        "pwd!@#$%^&*()_+-=[]{}|;':\",./<>?`~",
        "🔐🔑🗝️",
        "line1\nline2\ttab",
      )
    passwords.forEach { pwd ->
      assertEquals("round-trip failed for: $pwd", pwd, CredentialCrypto.decrypt(CredentialCrypto.encrypt(pwd)!!))
    }
  }

  @Test
  fun instrumentedContextIsAvailable_sanityCheck() {
    // 确认测试跑在真实设备上下文而非 JVM stub
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    assertEquals("com.viceren.tplayer.debug", context.packageName)
  }
}