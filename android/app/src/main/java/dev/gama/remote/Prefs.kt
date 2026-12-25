// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.Context
import java.security.SecureRandom

/** Pengaturan yang disimpan di HP: username/password untuk login, dan port server. */
object Prefs {
    private const val FILE = "remote_monitor_prefs"
    private const val KEY_USERNAME = "username"
    private const val KEY_PASSWORD = "password"
    const val PORT = 8765
    private const val DEFAULT_USERNAME = "gama"

    fun username(ctx: Context): String {
        val sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return sp.getString(KEY_USERNAME, null) ?: DEFAULT_USERNAME.also { setUsername(ctx, it) }
    }

    fun setUsername(ctx: Context, value: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY_USERNAME, value).apply()
    }

    fun password(ctx: Context): String {
        val sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        var p = sp.getString(KEY_PASSWORD, null)
        if (p == null) {
            p = randomPassword()
            sp.edit().putString(KEY_PASSWORD, p).apply()
        }
        return p
    }

    fun setPassword(ctx: Context, value: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY_PASSWORD, value).apply()
    }

    /** Dipakai kalau user menekan "buat ulang password" — password acak baru yang aman. */
    fun regeneratePassword(ctx: Context): String {
        val p = randomPassword()
        setPassword(ctx, p)
        return p
    }

    private fun randomPassword(): String {
        // Kata-kata biasa + angka supaya mudah diketik manual di iPhone kalau perlu, tapi tetap
        // sulit ditebak (jauh lebih panjang dari password 4-6 digit biasa).
        val bytes = ByteArray(9)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
