@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package openpost.shell

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import openpost.data.SessionStore
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * The connections in the app's defaults; each token in the Keychain, on this device only — it does not travel
 * with a backup to another phone.
 */
class IosSessionStore : SessionStore {
    private val defaults = NSUserDefaults.standardUserDefaults

    override fun loadConnections(): String? = defaults.stringForKey(CONNECTIONS)
    override fun saveConnections(json: String) = defaults.setObject(json, forKey = CONNECTIONS)

    override suspend fun saveToken(connId: String, token: String) {
        deleteToken(connId)
        val data = NSString.create(string = token).dataUsingEncoding(NSUTF8StringEncoding)
        val status = withItem(
            connId,
            { it(kSecValueData, CFBridgingRetain(data), true) },
            { it(kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly, false) },
        ) { SecItemAdd(it, null) }
        check(status == errSecSuccess) { "Keychain refused the token ($status)" }
    }

    override suspend fun readToken(connId: String): String? = memScoped {
        val result = alloc<CFTypeRefVar>()
        val status = withItem(
            connId,
            { it(kSecReturnData, kCFBooleanTrue, false) },
            { it(kSecMatchLimit, kSecMatchLimitOne, false) },
        ) { SecItemCopyMatching(it, result.ptr) }
        if (status != errSecSuccess) return null
        val data = CFBridgingRelease(result.value) as? NSData ?: return null
        NSString.create(data = data, encoding = NSUTF8StringEncoding) as String?
    }

    override suspend fun deleteToken(connId: String) {
        withItem(connId) { SecItemDelete(it) }
    }

    /** The query naming one token, with [more] pairs; what was retained for it is released after [block]. */
    private fun <T> withItem(
        connId: String,
        vararg more: ((CFTypeRef?, CFTypeRef?, Boolean) -> Unit) -> Unit,
        block: (CFDictionaryRef?) -> T,
    ): T {
        val query = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val owned = mutableListOf<CFTypeRef?>()
        val put = { key: CFTypeRef?, value: CFTypeRef?, retained: Boolean ->
            CFDictionaryAddValue(query, key, value)
            if (retained) owned.add(value)
            Unit
        }
        put(kSecClass, kSecClassGenericPassword, false)
        put(kSecAttrService, CFBridgingRetain(SERVICE), true)
        put(kSecAttrAccount, CFBridgingRetain(connId), true)
        more.forEach { it(put) }
        try {
            return block(query)
        } finally {
            owned.forEach { CFRelease(it) }
            CFRelease(query)
        }
    }

    private companion object {
        const val CONNECTIONS = "openpost.connections"
        const val SERVICE = "app.openpost.tokens"
    }
}
