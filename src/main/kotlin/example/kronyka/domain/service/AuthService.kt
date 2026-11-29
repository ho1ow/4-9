package example.kronyka.domain.service

import example.kronyka.domain.model.User

interface AuthService {
    fun register(username: String, password: String, fullName: String): User
    fun login(username: String, password: String): User
}

