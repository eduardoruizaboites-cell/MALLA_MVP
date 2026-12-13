package com.malla.mvp.identity

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import android.content.SharedPreferences

object IdentityManager {
    private const val TAG = "IdentityManager"
    private const val KEY_ALIAS = "malla_identity"
    private const val USER_NAME_KEY = "user_name"
    private const val USER_STATUS_KEY = "user_status"
    private const val AVATAR_FILE = "avatar.jpg"
    private const val BANNER_FILE = "banner.jpg"
    private const val ID_PREFS = "identity_id_prefs"
    private const val PERSISTENT_ID_KEY = "persistent_id"

    // B4.3: Split Identity DH Key (D7 dual-path)
    private const val KEY_ALIAS_DH = "malla_identity_dh"
    private const val KEY_ALIAS_AES_WRAP = "malla_identity_dh_wrap"
    private const val DH_PREFS = "identity_dh_prefs"
    private const val PREF_WRAPPED_PRIV = "wrapped_ik_dh"
    private const val PREF_PUB_KEY = "ik_dh_pub"
    private const val PREF_IK_DH_SIG = "ik_dh_sig"

    val deviceId: String = java.util.UUID.randomUUID().toString().take(8)

    @Volatile private var cachedPublicKeyBase64: String? = null
    @Volatile private var cachedIdentityId: String? = null
    private var appContext: Context? = null

    // Avatar reactivo
    private val _avatarBitmap = MutableStateFlow<Bitmap?>(null)
    val avatarBitmap: StateFlow<Bitmap?> = _avatarBitmap

    fun init(context: Context) {
        appContext = context.applicationContext
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!ks.containsAlias(KEY_ALIAS)) {
                generateKeyPair()
                Log.d(TAG, "[IDENTITY] Nuevo keypair ECDH generado en Keystore")
            } else {
                Log.d(TAG, "[IDENTITY] Keypair existente cargado del Keystore")
            }
            getPublicKeyBase64()
            
            // B4.3: Generar la llave DH (IK_dh) si no existe
            initDhKey()
            
            // Cargar avatar guardado al inicio
            val bitmap = loadAvatar(context)
            if (bitmap != null) _avatarBitmap.value = bitmap
        } catch (e: Exception) {
            Log.e(TAG, "[IDENTITY:ERR] Error inicializando identidad: ${e.message}", e)
        }
    }

    private fun generateKeyPair() {
        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        kpg.initialize(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(false)
                .build()
        )
        kpg.generateKeyPair()
    }

    fun getPublicKeyBase64(): String? {
        cachedPublicKeyBase64?.let { return it }
        return try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val entry = ks.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry
                ?: throw IllegalStateException("Keypair no encontrado")
            val base64 = Base64.encodeToString(entry.certificate.publicKey.encoded, Base64.NO_WRAP)
            cachedPublicKeyBase64 = base64
            base64
        } catch (e: Exception) {
            Log.e(TAG, "[IDENTITY:ERR] No se pudo obtener clave pública: ${e.message}", e)
            null
        }
    }

    fun getIdentityId(): String {
        cachedIdentityId?.let { return it }
        val pubKey = getPublicKeyBase64()
        val id = if (pubKey != null) {
            deriveUserIdFromPubKey(pubKey)
        } else {
            getOrCreatePersistentId()
        }
        cachedIdentityId = id
        return id
    }

    private fun deriveUserIdFromPubKey(pubKeyBase64: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(pubKeyBase64.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun getOrCreatePersistentId(): String {
        val context = appContext
            ?: return java.util.UUID.randomUUID().toString().replace("-", "").take(16)
        val prefs = context.getSharedPreferences(ID_PREFS, Context.MODE_PRIVATE)
        var id = prefs.getString(PERSISTENT_ID_KEY, null)
        if (id == null || id.length != 16 || id.contains("-")) {
            id = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
            prefs.edit().putString(PERSISTENT_ID_KEY, id).apply()
        }
        return id
    }

    fun getPrivateKey(): PrivateKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val entry = ks.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry
            ?: throw IllegalStateException("Keypair no encontrado en Keystore")
        return entry.privateKey
    }

    fun getUserName(context: Context): String {
        val prefs = context.getSharedPreferences("identity", Context.MODE_PRIVATE)
        return prefs.getString(USER_NAME_KEY, "Usuario Malla") ?: "Usuario Malla"
    }

    fun setUserName(context: Context, name: String) {
        context.getSharedPreferences("identity", Context.MODE_PRIVATE).edit().putString(USER_NAME_KEY, name).apply()
    }

    fun getUserStatus(context: Context): String {
        val prefs = context.getSharedPreferences("identity", Context.MODE_PRIVATE)
        return prefs.getString(USER_STATUS_KEY, "Conectado") ?: "Conectado"
    }

    fun setUserStatus(context: Context, status: String) {
        context.getSharedPreferences("identity", Context.MODE_PRIVATE).edit().putString(USER_STATUS_KEY, status).apply()
    }

    fun saveAvatar(context: Context, uri: Uri): Bitmap? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri)
            val bitmap = BitmapFactory.decodeStream(inputStream)
            val file = File(context.filesDir, AVATAR_FILE)
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out) }
            _avatarBitmap.value = bitmap
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    fun loadAvatar(context: Context): Bitmap? {
        val file = File(context.filesDir, AVATAR_FILE)
        return if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
    }

    fun saveBanner(context: Context, uri: Uri): Bitmap? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri)
            val bitmap = BitmapFactory.decodeStream(inputStream)
            val file = File(context.filesDir, BANNER_FILE)
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out) }
            bitmap
        } catch (e: Exception) {
            null
        }
    }

    fun loadBanner(context: Context): Bitmap? {
        val file = File(context.filesDir, BANNER_FILE)
        return if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
    }

    fun isRegistrationComplete(context: Context): Boolean {
        val prefs = context.getSharedPreferences("identity", Context.MODE_PRIVATE)
        return prefs.getBoolean("registration_complete", false)
    }

    fun isVisibleInBle(context: Context): Boolean {
        val prefs = context.getSharedPreferences("identity", Context.MODE_PRIVATE)
        return prefs.getBoolean("visible_in_ble", true)
    }

    fun setVisibleInBle(context: Context, visible: Boolean) {
        context.getSharedPreferences("identity", Context.MODE_PRIVATE).edit()
            .putBoolean("visible_in_ble", visible).apply()
    }

    fun setRegistrationComplete(context: Context, complete: Boolean) {
        context.getSharedPreferences("identity", Context.MODE_PRIVATE).edit().putBoolean("registration_complete", complete).apply()
    }

    // ═══════════════════════════════════════════════════════════════
    // B4.3: Split Identity DH Key (D7 dual-path)
    // ═══════════════════════════════════════════════════════════════
    fun getDhPublicKeyBytes(): ByteArray? {
        val prefs = appContext?.getSharedPreferences(DH_PREFS, Context.MODE_PRIVATE) ?: return null
        val b64 = prefs.getString(PREF_PUB_KEY, null) ?: return null
        return Base64.decode(b64, Base64.NO_WRAP)
    }

    fun getDhSignature(): ByteArray? {
        val prefs = appContext?.getSharedPreferences(DH_PREFS, Context.MODE_PRIVATE) ?: return null
        val b64 = prefs.getString(PREF_IK_DH_SIG, null) ?: return null
        return Base64.decode(b64, Base64.NO_WRAP)
    }

    fun initDhKey() {
        val context = appContext ?: return
        val prefs = context.getSharedPreferences(DH_PREFS, Context.MODE_PRIVATE)

        // Estado ya persistido: validar coherencia antes de confiar en él
        if (prefs.contains(PREF_PUB_KEY) && prefs.contains(PREF_IK_DH_SIG)) {
            val apiLow = Build.VERSION.SDK_INT < 31
            val hwPathMissingWrapped = apiLow && !prefs.contains(PREF_WRAPPED_PRIV)
            if (hwPathMissingWrapped) {
                Log.w(TAG, "[DH:INIT] Inconsistente (API<31 sin wrapped). Regenerando.")
                prefs.edit().clear().apply()
            } else {
                Log.d(TAG, "[DH:INIT] Estado OK (API ${Build.VERSION.SDK_INT}). No regenera.")
                return
            }
        }

        try {
            // Triple: (pubBytes, sigBytes, pathUsed). Asignación en expresión, no en ramas.
            val (pubBytes, sigBytes, pathUsed) = if (Build.VERSION.SDK_INT >= 31) {
                try {
                    val pair = generateDhKeyHardware(context)
                    Triple(pair.first, pair.second, "hardware")
                } catch (e: Exception) {
                    Log.e(TAG, "[DH:INIT] Hardware falló (API ${Build.VERSION.SDK_INT}): ${e.message} — fallback software")
                    val pair = generateDhKeySoftware(context)
                    Triple(pair.first, pair.second, "software_fallback")
                }
            } else {
                val pair = generateDhKeySoftware(context)
                Triple(pair.first, pair.second, "software")
            }

            val b64Pub = Base64.encodeToString(pubBytes, Base64.NO_WRAP)
            val b64Sig = Base64.encodeToString(sigBytes, Base64.NO_WRAP)
            prefs.edit().putString(PREF_PUB_KEY, b64Pub).putString(PREF_IK_DH_SIG, b64Sig).apply()
            val wrappedFlag = if (prefs.contains(PREF_WRAPPED_PRIV)) "YES" else "NO"
            Log.d(TAG, "[DH:INIT] OK path=$pathUsed pub=${pubBytes.size}B sig=${sigBytes.size}B wrapped=$wrappedFlag")
        } catch (e: Exception) {
            Log.e(TAG, "[DH:INIT] Fallo total generando IK_dh: ${e.message}", e)
        }
    }

    private fun generateDhKeyHardware(context: Context): Pair<ByteArray, ByteArray> {
        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        kpg.initialize(
            KeyGenParameterSpec.Builder(KEY_ALIAS_DH, KeyProperties.PURPOSE_AGREE_KEY)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .build()
        )
        val kp = kpg.generateKeyPair()
        val pubBytes = kp.public.encoded
        val sigBytes = java.security.Signature.getInstance("SHA256withECDSA").run {
            initSign(getPrivateKey())
            update(pubBytes)
            sign()
        }
        return Pair(pubBytes, sigBytes)
    }

    private fun generateDhKeySoftware(context: Context): Pair<ByteArray, ByteArray> {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val pubBytes = kp.public.encoded
        val privBytes = kp.private.encoded

        val sigBytes = java.security.Signature.getInstance("SHA256withECDSA").run {
            initSign(getPrivateKey())
            update(pubBytes)
            sign()
        }

        val aesKey = getOrCreateAesWrapKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(privBytes)
        
        val wrapped = iv + ciphertext
        val b64Wrapped = Base64.encodeToString(wrapped, Base64.NO_WRAP)
        context.getSharedPreferences(DH_PREFS, Context.MODE_PRIVATE).edit()
            .putString(PREF_WRAPPED_PRIV, b64Wrapped)
            .apply()

        return Pair(pubBytes, sigBytes)
    }

    private fun getOrCreateAesWrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(KEY_ALIAS_AES_WRAP)) {
            val kpg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            kpg.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS_AES_WRAP,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
            )
            kpg.generateKey()
        }
        return (ks.getEntry(KEY_ALIAS_AES_WRAP, null) as KeyStore.SecretKeyEntry).secretKey
    }

    fun getDhPrivateKey(): PrivateKey {
        val context = appContext ?: throw IllegalStateException("AppContext no inicializado")
        val prefs = context.getSharedPreferences(DH_PREFS, Context.MODE_PRIVATE)

        // Path 1: software — wrapped presente, privada recuperable
        val b64Wrapped = prefs.getString(PREF_WRAPPED_PRIV, null)
        if (b64Wrapped != null) {
            val wrapped = Base64.decode(b64Wrapped, Base64.NO_WRAP)
            val iv = wrapped.copyOfRange(0, 12)
            val ciphertext = wrapped.copyOfRange(12, wrapped.size)
            val aesKey = getOrCreateAesWrapKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
            val privBytes = cipher.doFinal(ciphertext)
            val kf = KeyFactory.getInstance("EC")
            return kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
        }

        // Path 2: hardware — API 31+ con PURPOSE_AGREE_KEY
        if (Build.VERSION.SDK_INT >= 31) {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val entry = ks.getEntry(KEY_ALIAS_DH, null) as? KeyStore.PrivateKeyEntry
            if (entry != null) return entry.privateKey
        }

        // Sin privada disponible: NO generar huérfana. Fallar visible.
        // initDhKey() es la única función que debe generar el par completo.
        Log.e(TAG, "[DH:PRIV] IK_dh no inicializada (API ${Build.VERSION.SDK_INT}). initDhKey() debe ejecutarse primero.")
        throw IllegalStateException("IK_dh no inicializada — ejecutar initDhKey() antes de getDhPrivateKey()")
    }

    fun doDhAgreement(peerPubKeyBytes: ByteArray): ByteArray {
        val kf = KeyFactory.getInstance("EC")
        val peerPubKey = kf.generatePublic(X509EncodedKeySpec(peerPubKeyBytes))
        
        val priv = getDhPrivateKey()
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(priv)
        ka.doPhase(peerPubKey, true)
        return ka.generateSecret()
    }

    fun wrapKey(data: ByteArray): ByteArray {
        val aesKey = getOrCreateAesWrapKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(data)
        return iv + ciphertext
    }

    fun unwrapKey(data: ByteArray): ByteArray {
        val aesKey = getOrCreateAesWrapKey()
        val iv = data.copyOfRange(0, 12)
        val ciphertext = data.copyOfRange(12, data.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }
}
