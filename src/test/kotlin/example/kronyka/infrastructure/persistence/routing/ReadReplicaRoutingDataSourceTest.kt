package example.kronyka.infrastructure.persistence.routing

import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.sql.Connection
import java.sql.SQLException
import javax.sql.DataSource

class ReadReplicaRoutingDataSourceTest {
    private val primary = mockk<DataSource>()
    private val replica = mockk<DataSource>()
    private val primaryConnection = mockk<Connection>()
    private val replicaConnection = mockk<Connection>()
    private val health = ReplicaHealth(replica)
    private val routing = ReadReplicaRoutingDataSource(health, primary, replica)

    @AfterEach
    fun clearTransactionState() = TransactionSynchronizationManager.clear()

    @Test
    fun `ordinary connections use primary`() {
        every { primary.connection } returns primaryConnection
        routing.connection shouldBe primaryConnection
        verify(exactly = 0) { replica.connection }
    }

    @Test
    fun `read only transactions use replica`() {
        TransactionSynchronizationManager.setActualTransactionActive(true)
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true)
        every { replica.connection } returns replicaConnection
        routing.connection shouldBe replicaConnection
        verify(exactly = 0) { primary.connection }
    }

    @Test
    fun `replica connection failure falls back to primary`() {
        TransactionSynchronizationManager.setActualTransactionActive(true)
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true)
        every { replica.connection } throws SQLException("Replica unavailable")
        every { primary.connection } returns primaryConnection
        justRun { primaryConnection.isReadOnly = true }
        routing.connection shouldBe primaryConnection
        health.isUp() shouldBe false
    }
}
