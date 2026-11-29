package example.kronyka.presentation.advice

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.sql.SQLException
import java.sql.SQLTransientConnectionException

class DatabaseUnavailableTest {
    private val handler = GlobalExceptionHandler()

    @Test
    fun `4_1 database down during failover maps to 503 with Retry-After`() {
        val response = handler.handleGenericException(RuntimeException(SQLTransientConnectionException("pool timeout")))
        response.statusCode.value() shouldBe 503
        response.headers.getFirst("Retry-After") shouldBe "2"
    }

    @Test
    fun `4_1 SQLState class 08 (connection exception) maps to 503`() {
        handler.handleGenericException(RuntimeException(SQLException("refused", "08001"))).statusCode.value() shouldBe 503
    }

    @Test
    fun `unexpected errors stay 500 without leaking details`() {
        val response = handler.handleGenericException(IllegalStateException("secret internals"))
        response.statusCode.value() shouldBe 500
        (response.body?.message?.contains("secret") ?: false) shouldBe false
    }
}
