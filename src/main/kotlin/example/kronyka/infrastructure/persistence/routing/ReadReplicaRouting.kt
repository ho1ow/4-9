package example.kronyka.infrastructure.persistence.routing

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import example.kronyka.infrastructure.config.FeatureFlagKeys
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import org.springframework.jdbc.datasource.LazyConnectionDataSourceProxy
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource
import org.springframework.transaction.support.TransactionSynchronizationManager
import javax.sql.DataSource

/**
 * Read/write split. Owners: A (routing rules, task A10) and C (replica in compose, task C10).
 *
 * Rule: a Spring transaction marked `@Transactional(readOnly = true)` goes to the replica,
 * everything else (writes, Exposed `newSuspendedTransaction`, no transaction) goes to the primary.
 *
 * MUST stay on the primary (stale reads are wrong there):
 * - Dutch price and buy-now, Vickrey commit/reveal, settlement, auth.
 * Verified with the toggle on: 483/500 `GET /api/auctions` transactions ran on the replica.
 * `ExposedAuctionRepository.findById/findAll/findExpiredUnsettledVickreyAuctions` are
 * `readOnly = true`, so these ALSO route to the replica today and must be fixed (A10):
 * - Dutch price (`getDutchPrice`) and buy-now pre-read,
 * - the settlement scheduler (`findExpiredUnsettledVickreyAuctions` + `findById` in `settleAuction`).
 * Fix: run them inside a non-read-only transaction (use case in `application/`), or add an
 * explicit primary hint. Document the accepted lag for list/detail (target < 100 ms).
 */
enum class DataSourceRole { PRIMARY, REPLICA }

class ReadReplicaRoutingDataSource : AbstractRoutingDataSource() {
    override fun determineCurrentLookupKey(): DataSourceRole =
        if (TransactionSynchronizationManager.isActualTransactionActive() &&
            TransactionSynchronizationManager.isCurrentTransactionReadOnly()
        ) DataSourceRole.REPLICA else DataSourceRole.PRIMARY
}

/**
 * Only active when `kronyka.feature.read-replica.enabled=true`; otherwise Spring Boot's single
 * auto-configured DataSource is used (Phase 1 behaviour).
 */
@Configuration
@ConditionalOnProperty(name = [FeatureFlagKeys.READ_REPLICA], havingValue = "true")
class ReadReplicaDataSourceConfig {

    @Bean
    @Primary
    fun dataSource(
        @Value("\${spring.datasource.url}") primaryUrl: String,
        @Value("\${kronyka.datasource.replica.url}") replicaUrl: String,
        @Value("\${spring.datasource.username}") username: String,
        @Value("\${spring.datasource.password}") password: String,
        @Value("\${kronyka.datasource.pool-size:10}") poolSize: Int,
    ): DataSource {
        val primary = pool("primary", primaryUrl, username, password, poolSize)
        val replica = pool("replica", replicaUrl, username, password, poolSize)
        val routing = ReadReplicaRoutingDataSource().apply {
            setTargetDataSources(mapOf<Any, Any>(DataSourceRole.PRIMARY to primary, DataSourceRole.REPLICA to replica))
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
            isReadOnly = name == "replica"
        })
}
