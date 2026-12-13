// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.Context
import java.security.SecureRandom

/** Pengaturan yang disimpan di HP: token rahasia dan port server. */
object Prefs {
    private const val FILE = "remote_monitor_prefs"
    private const val KEY_TOKEN = "token"
    const val PORT = 8765

    fun token(ctx: Context): String {
        val sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        var t = sp.getString(KEY_TOKEN, null)
        if (t == null) {
            t = randomToken()
            sp.edit().putString(KEY_TOKEN, t).apply()
        }
        return t
    }

    fun regenerateToken(ctx: Context): String {
        val t = randomToken()
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY_TOKEN, t).apply()
        return t
    }

    private fun randomToken(): String {
        val bytes = ByteArray(18)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
