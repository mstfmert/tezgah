package io.github.mstfmert.tezgah.server.db

import io.github.mstfmert.tezgah.shared.UserDto
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll

class UserRepository(private val db: Db) {
    data class Credentials(val user: UserDto, val passwordHash: String)

    /** Returns null when the email is already registered. */
    suspend fun create(email: String, passwordHash: String, displayName: String, now: Long = System.currentTimeMillis()): UserDto? =
        db.query {
            val exists = Users.selectAll().where { Users.email eq email }.any()
            if (exists) return@query null
            val id = Users.insertAndGetId {
                it[Users.email] = email
                it[Users.passwordHash] = passwordHash
                it[Users.displayName] = displayName
                it[createdAt] = now
            }
            UserDto(id.value, displayName, now)
        }

    suspend fun findByEmail(email: String): Credentials? = db.query {
        Users.selectAll().where { Users.email eq email }.singleOrNull()
            ?.let { Credentials(it.toUser(), it[Users.passwordHash]) }
    }

    suspend fun findById(id: Long): UserDto? = db.query {
        Users.selectAll().where { Users.id eq id }.singleOrNull()?.toUser()
    }

    suspend fun count(): Long = db.query { Users.selectAll().count() }
}

fun ResultRow.toUser() = UserDto(this[Users.id].value, this[Users.displayName], this[Users.createdAt])
