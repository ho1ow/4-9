package example.kronyka.domain.repository

import example.kronyka.domain.model.User
import kotlin.uuid.Uuid

interface UserRepository {
    fun findById(id: Uuid): User?
    fun findByUsername(username: String): User?
    fun existsByUsername(username: String): Boolean
    fun create(username: String, passwordHash: String, fullName: String): User
    fun update(user: User): Boolean
    fun delete(id: Uuid): Boolean
}