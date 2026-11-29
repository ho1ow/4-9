package example.kronyka.infrastructure.security

import example.kronyka.domain.model.AppException
import example.kronyka.domain.model.User
import example.kronyka.domain.repository.UserRepository
import example.kronyka.domain.service.AuthService
import example.kronyka.presentation.dto.ErrorCode
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service

@Service
class AuthServiceImpl(
    private val userRepository: UserRepository,
    private val passwordEncoder: PasswordEncoder
) : AuthService {

    /** V5: a real BCrypt hash, so unknown users cost the same time as wrong passwords. */
    private val dummyHash: String by lazy { passwordEncoder.encode("timing-equalizer-not-a-password") ?: "" }

    override suspend fun register(username: String, password: String, fullName: String): User {
        // V18: usernames are case-insensitive ("Alice" and "alice" are the same account).
        val trimmedUsername = username.trim().lowercase()
        val trimmedFullName = fullName.trim()

        require(trimmedUsername.isNotBlank()) { "Username cannot be blank" }
        require(password.isNotBlank()) { "Password cannot be blank" }
        require(trimmedFullName.isNotBlank()) { "Full name cannot be blank" }

        if (userRepository.existsByUsername(trimmedUsername)) {
            throw AppException(ErrorCode.USER_ALREADY_EXISTS, "Username '$trimmedUsername' is already taken")
        }

        val passwordHash = passwordEncoder.encode(password)
            ?: throw IllegalStateException("Password encoding failed")

        return userRepository.create(
            username = trimmedUsername,
            passwordHash = passwordHash,
            fullName = trimmedFullName
        )
    }

    override suspend fun login(username: String, password: String): User {
        val trimmedUsername = username.trim().lowercase()

        require(trimmedUsername.isNotBlank()) { "Username cannot be blank" }
        require(password.isNotBlank()) { "Password cannot be blank" }

        val user = userRepository.findByUsername(trimmedUsername)
        if (user == null) {
            passwordEncoder.matches(password, dummyHash) // V5: same cost as a real check
            throw AppException(ErrorCode.INVALID_CREDENTIALS)
        }

        if (!passwordEncoder.matches(password, user.passwordHash)) {
            throw AppException(ErrorCode.INVALID_CREDENTIALS)
        }

        return user
    }
}
