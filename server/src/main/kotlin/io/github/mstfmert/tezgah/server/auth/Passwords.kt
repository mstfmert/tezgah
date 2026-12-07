package io.github.mstfmert.tezgah.server.auth

import at.favre.lib.crypto.bcrypt.BCrypt

object Passwords {
    private const val COST = 12

    fun hash(password: String): String = BCrypt.withDefaults().hashToString(COST, password.toCharArray())

    fun verify(password: String, hash: String): Boolean =
        hash.isNotEmpty() && BCrypt.verifyer().verify(password.toCharArray(), hash.toCharArray()).verified

    /** A real hash to compare against when the email is unknown, so timing doesn't reveal accounts. */
    val dummyHash: String by lazy { hash("not-a-real-password") }
}
