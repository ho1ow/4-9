package example.kronyka.infrastructure.persistence

import example.kronyka.domain.model.AppException
import example.kronyka.presentation.dto.ErrorCode

import example.kronyka.infrastructure.persistence.tables.UserTable
import example.kronyka.domain.model.User
import example.kronyka.domain.repository.UserRepository
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import kotlin.time.Clock
import kotlin.uuid.Uuid

@Repository
@OptIn(kotlin.uuid.ExperimentalUuidApi::class)
class ExposedUserRepository : UserRepository {

    @Transactional
    override fun findById(id: Uuid): User? = run {
        UserTable.selectAll().where { UserTable.id eq id }
            .singleOrNull()
            ?.toDomain()
    }

    @Transactional
    override fun findByUsername(username: String): User? = run {
        UserTable.selectAll().where { UserTable.username eq username }
            .singleOrNull()
            ?.toDomain()
    }

    @Transactional
    override fun existsByUsername(username: String): Boolean = run {
        !UserTable.selectAll().where { UserTable.username eq username }.empty()
    }

    /**
     * A2: the unique index is the real guard against concurrent registrations.
     * A duplicate is reported as 409 USER_ALREADY_EXISTS instead of leaking the SQL error.
     */
    @Transactional
    override fun create(username: String, passwordHash: String, fullName: String): User =
        try {
            insertUser(username, passwordHash, fullName)
        } catch (ex: Exception) {
            if (isUniqueViolation(ex)) throw AppException(ErrorCode.USER_ALREADY_EXISTS, "Username '$username' is already taken")
            throw ex
        }

    private fun isUniqueViolation(ex: Throwable): Boolean =
        generateSequence(ex) { it.cause }.take(10).filterIsInstance<java.sql.SQLException>().any { it.sqlState == "23505" }

    private fun insertUser(username: String, passwordHash: String, fullName: String): User = run {
        val id = Uuid.generateV7()
        val now = Clock.System.now()
        UserTable.insert {
            it[UserTable.id] = id
            it[UserTable.username] = username
            it[UserTable.passwordHash] = passwordHash
            it[UserTable.fullName] = fullName
            it[UserTable.createdAt] = now
        }

        User(
            id = id,
            username = username,
            passwordHash = passwordHash,
            fullName = fullName,
            createdAt = now
        )
    }

    // ---------------------------------------------------------------------

    @Transactional
    override fun update(user: User): Boolean = run {
        UserTable.update({ UserTable.id eq user.id }) {
            it[UserTable.username] = user.username
            it[UserTable.passwordHash] = user.passwordHash
            it[UserTable.fullName] = user.fullName
        } > 0
    }

    @Transactional
    override fun delete(id: Uuid): Boolean = run {
        UserTable.deleteWhere { UserTable.id eq id } > 0
    }

    private fun ResultRow.toDomain(): User = User(
        id = this[UserTable.id],
        username = this[UserTable.username],
        passwordHash = this[UserTable.passwordHash],
        fullName = this[UserTable.fullName],
        createdAt = this[UserTable.createdAt]
    )
}

