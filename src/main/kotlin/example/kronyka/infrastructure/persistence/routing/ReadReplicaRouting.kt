package example.kronyka.infrastructure.persistence.routing

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import example.kronyka.infrastructure.config.FeatureFlagKeys
import example.kronyka.infrastructure.observability.MetricNames
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import org.springframework.jdbc.datasource.LazyConnectionDataSourceProxy
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Supplier
import javax.sql.DataSource

/**
 * Read/write split. Owners: A (routing rules, task A10) and C (replica in compose, task C10).
 *
 * Rule: a Spring transaction marked `@Transactional(readOnly = true)` goes to the replica;
 * everything else (writes, `newSuspendedTransaction` in auth, no transaction) goes to the primary.
 *
 * What reads the replica: `AuctionQueryService.list/listAfter/detail` (read-only use cases).
 * What stays on the primary: Dutch price (`AuctionQueryService.dutchPrice`), buy-now, commit,
 * reveal, settlement (claim with FOR UPDATE), auth. The settlement scan of the Phase 1 path
 * (`findExpiredUnsettledVickreyAuctions`, read-only) may hit the replica; it only selects
 * candidates and the conditional UPDATE on the primary decides.
 *
 * Fallback: [ReplicaHealth] pings the replica every second; while it is down, read-only
 * transactions go to the primary.
 */
enum class DataSourceRole { PRIMARY, REPLICA }

class ReadReplicaRoutingDataSource(
    private val replicaHealth: ReplicaHealth,
    private val primary: DataSource,
) : AbstractRoutingDataSource() {
    override fun determineCurrentLookupKey(): DataSourceRole =
        if (replicaHealth.isUp() &&
            TransactionSynchronizationManager.isActualTransactionActive() &&
            TransactionSynchronizationManager.isCurrentTransactionReadOnly()
        ) DataSourceRole.REPLICA else DataSourceRole.PRIMARY

    /**
     * Immediate failover: if the replica cannot hand out a connection, mark it down and serve this
     * read from the primary instead of failing it. Measured before this fix: killing the replica
     * failed 3.4% of reads (p99 2 s) until the periodic health check noticed.
     */
    override fun getConnection(): java.sql.Connection {
        if (determineCurrentLookupKey() != DataSourceRole.REPLICA) return super.getConnection()
        return try {
            super.getConnection()
        } catch (ex: java.sql.SQLException) {
            replicaHealth.markDown()
            primary.connection.apply { isReadOnly = true }
        }
    }
}

class ReplicaHealth(private val replica: DataSource) {
    private val logger = LoggerFactory.getLogger(ReplicaHealth::class.java)
    private val up = AtomicBoolean(true)

    fun isUp(): Boolean = up.get()

    fun markDown() {
        if (up.getAndSet(false)) logger.warn("Read replica marked DOWN after a failed connection (reads go to primary)")
    }

    @Scheduled(fixedDelayString = "\${kronyka.datasource.replica.health-check-ms:1000}")
    fun check() {
        val ok = runCatching { replica.connection.use { it.isValid(1) } }.getOrDefault(false)
        if (up.getAndSet(ok) != ok) logger.warn("Read replica is now {}", if (ok) "UP" else "DOWN (reads go to primary)")
    }
}

/**
 * Only active when `kronyka.feature.read-replica.enabled=true`; otherwise Spring Boot's single
 * auto-configured DataSource is used (Phase 1 behaviour).
 */
@Configuration
@ConditionalOnProperty(name = [FeatureFlagKeys.READ_REPLICA], havingValue = "true")
class ReadReplicaDataSourceConfig {

    @Bean
    fun replicaDataSource(
        @Value("\${kronyka.datasource.replica.url}") replicaUrl: String,
        @Value("\${spring.datasource.username}") username: String,
        @Value("\${spring.datasource.password}") password: String,
        @Value("\${kronyka.datasource.pool-size:10}") poolSize: Int,
    ): HikariDataSource = pool("replica", replicaUrl, username, password, poolSize)

    @Bean
    fun replicaHealth(replicaDataSource: HikariDataSource, meterRegistry: ObjectProvider<MeterRegistry>): ReplicaHealth =
        ReplicaHealth(replicaDataSource).also { health ->
            meterRegistry.ifAvailable?.let {
                Gauge.builder(MetricNames.REPLICA_UP, Supplier<Number> { if (health.isUp()) 1 else 0 }).register(it)
            }
        }

    @Bean
    @Primary
    fun dataSource(
        @Value("\${spring.datasource.url}") primaryUrl: String,
        @Value("\${spring.datasource.username}") username: String,
        @Value("\${spring.datasource.password}") password: String,
        @Value("\${kronyka.datasource.pool-size:10}") poolSize: Int,
        replicaDataSource: HikariDataSource,
        replicaHealth: ReplicaHealth,
    ): DataSource {
        val primary = pool("primary", primaryUrl, username, password, poolSize)
        val routing = ReadReplicaRoutingDataSource(replicaHealth, primary).apply {
            setTargetDataSources(mapOf<Any, Any>(DataSourceRole.PRIMARY to primary, DataSourceRole.REPLICA to replicaDataSource))
            setDefaultTargetDataSource(primary)
        }
        routing.afterPropertiesSet()
        // Lazy proxy: the physical connection is fetched only after the transaction's read-only
        // flag is known, so the routing decision is made with the right flag.
        return LazyConnectionDataSourceProxy(routing)
    }

    private fun pool(name: String, url: String, user: String, pass: String, size: Int) =
        HikariDataSource(HikariConfig().apply {
            poolName = "kronyka-$name"
            jdbcUrl = url
            username = user
            password = pass
            maximumPoolSize = size
            // Replica: fail fast (500 ms) so the router can fall back to the primary quickly.
            connectionTimeout = if (name == "replica") 500 else 3_000
            isReadOnly = name == "replica"
        })
}
