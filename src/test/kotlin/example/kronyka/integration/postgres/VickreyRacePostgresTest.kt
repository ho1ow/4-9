package example.kronyka.integration.postgres

import example.kronyka.application.auction.SettlementService
import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.AuctionType
import example.kronyka.domain.model.VickreyAuction
import example.kronyka.domain.model.VickreyBid
import example.kronyka.domain.repository.AuctionRepository
import example.kronyka.domain.repository.VickreyBidRepository
import example.kronyka.domain.service.VickreyAuctionService
import example.kronyka.domain.service.matchesBlindHash
import example.kronyka.infrastructure.persistence.ExposedAuctionRepository
import example.kronyka.infrastructure.persistence.ExposedVickreyBidRepository
import example.kronyka.infrastructure.persistence.tables.UserTable
import io.kotest.matchers.shouldBe
import org.jetbrains.exposed.v1.jdbc.insert
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * Races on a real PostgreSQL (H2 cannot reproduce them). The interleaving is forced: one transaction is
 * paused right before its bid write (latch), the other operation runs and commits, then the first resumes.
 *
 * Run: KRONYKA_PG_TEST_URL=jdbc:postgresql://host:5432/<disposable db> ./gradlew test --tests '*RacePostgres*'
 * The database must be disposable: tables are created with generate-ddl.
 */
@EnabledIfEnvironmentVariable(named = "KRONYKA_PG_TEST_URL", matches = "jdbc:postgresql:.*")
@SpringBootTest(
    properties = [
        "spring.datasource.url=\${KRONYKA_PG_TEST_URL}",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.datasource.username=\${KRONYKA_PG_TEST_USER:kronyka}",
        "spring.datasource.password=\${KRONYKA_PG_TEST_PASSWORD:kronyka_secret}",
        "spring.exposed.generate-ddl=true",
        "kronyka.auction.settlement.enabled=false",
    ]
)
class VickreyRacePostgresTest {
    @Autowired lateinit var auctions: ExposedAuctionRepository
    @Autowired lateinit var bids: ExposedVickreyBidRepository
    @Autowired lateinit var settlement: SettlementService
    @Autowired lateinit var service: VickreyAuctionService
    @Autowired lateinit var txManager: PlatformTransactionManager

    private val tx by lazy { TransactionTemplate(txManager) }
    private val pool = Executors.newFixedThreadPool(2)

    private fun user(): Uuid = Uuid.random().also { id ->
        tx.execute {
            UserTable.insert {
                it[UserTable.id] = id
                it[username] = "race_$id".take(50)
                it[passwordHash] = "x"
                it[fullName] = "Race user"
                it[createdAt] = Clock.System.now()
            }
        }
    }

    private fun auction(commitEndIn: kotlin.time.Duration, revealEndIn: kotlin.time.Duration): VickreyAuction {
        val now = Clock.System.now()
        val a = VickreyAuction(
            id = Uuid.random(), sellerId = user(), title = "race", type = AuctionType.VICKREY,
            status = AuctionStatus.COMMIT, startTime = now - 1.minutes, endTime = now + revealEndIn,
            version = 0, createdAt = now, reservePrice = 100,
            commitEndTime = now + commitEndIn, revealEndTime = now + revealEndIn,
        )
        tx.execute { auctions.save(a) }
        return a
    }

    private fun hash(bid: Long, salt: String) = MessageDigest.getInstance("SHA-256")
        .digest("${bid}_$salt".toByteArray()).joinToString("") { "%02x".format(it) }

    /** Bid repository that blocks the paused thread right before it writes a bid. */
    private class PausingBids(private val d: VickreyBidRepository, val reached: CountDownLatch, val resume: CountDownLatch) :
        VickreyBidRepository by d {
        override fun upsert(bid: VickreyBid) { pause(); d.upsert(bid) }
        override fun upsertReturning(bid: VickreyBid): VickreyBid { pause(); return d.upsertReturning(bid) }
        private fun pause() { reached.countDown(); resume.await(20, TimeUnit.SECONDS) }
    }

    private fun stored(auctionId: Uuid, bidder: Uuid) = tx.execute { bids.findByAuctionIdAndBidderId(auctionId, bidder) }

    /**
     * Race 1: a bidder's two first commitments race; the late one (B) checked the deadline, then the other
     * (A) is stored and revealed after the deadline. B must not overwrite the revealed bid.
     */
    @Test
    fun `late first commitment does not overwrite a revealed bid`() {
        val a = auction(commitEndIn = 2.seconds, revealEndIn = 2.minutes)
        val bidder = user()
        val reached = CountDownLatch(1); val resume = CountDownLatch(1)
        val pausedService = VickreyAuctionService(auctions, PausingBids(bids, reached, resume))

        val late = pool.submit<Result<Unit>> {
            runCatching { tx.execute { pausedService.commitBid(a.id, bidder, hash(900, "late-salt-0123456789"), 1000) }; Unit }
        }
        reached.await(10, TimeUnit.SECONDS) shouldBe true                       // B passed its deadline check
        tx.execute { service.commitBid(a.id, bidder, hash(500, "first-salt-0123456789"), 1000) }
        while (Clock.System.now() < a.commitEndTime + 100.milliseconds) Thread.sleep(50)
        tx.execute { service.revealBid(a.id, bidder, 500, "first-salt-0123456789") }   // A revealed: 200
        resume.countDown()
        late.get(30, TimeUnit.SECONDS)

        val bid = stored(a.id, bidder)!!
        bid.isRevealed shouldBe true
        bid.actualBid shouldBe 500L
        matchesBlindHash(bid.blindHash, 500, "first-salt-0123456789") shouldBe true
    }

    /**
     * Race 2: a reveal that passed its deadline check is still uncommitted when settlement runs.
     * Either the reveal is counted, or it must be rejected; it must never succeed and be ignored.
     */
    @Test
    fun `reveal racing settlement is counted or rejected, never lost`() {
        val a = auction(commitEndIn = 1.seconds, revealEndIn = 3.seconds)
        val low = user(); val high = user()
        tx.execute { service.commitBid(a.id, low, hash(300, "low-salt-0123456789"), 1000) }
        tx.execute { service.commitBid(a.id, high, hash(800, "high-salt-0123456789"), 1000) }
        while (Clock.System.now() < a.commitEndTime + 100.milliseconds) Thread.sleep(50)
        tx.execute { service.revealBid(a.id, low, 300, "low-salt-0123456789") }

        val reached = CountDownLatch(1); val resume = CountDownLatch(1)
        val pausedService = VickreyAuctionService(auctions, PausingBids(bids, reached, resume))
        val reveal = pool.submit<Result<Unit>> {
            runCatching { tx.execute { pausedService.revealBid(a.id, high, 800, "high-salt-0123456789") }; Unit }
        }
        reached.await(10, TimeUnit.SECONDS) shouldBe true                       // reveal passed its check
        while (Clock.System.now() < a.revealEndTime + 100.milliseconds) Thread.sleep(50)
        settlement.settleClaimedBatch(10, Clock.System.now())                   // settlement while reveal is in flight
        resume.countDown()
        val revealResult = reveal.get(30, TimeUnit.SECONDS)
        settlement.settleClaimedBatch(10, Clock.System.now())                   // next scheduler round

        val settled = tx.execute { auctions.findById(a.id) } as VickreyAuction
        settled.status shouldBe AuctionStatus.SETTLED
        if (revealResult.isSuccess) {
            settled.winnerId shouldBe high                                      // a successful reveal must count
            settled.finalPrice shouldBe 300L
        } else {
            settled.winnerId shouldBe low
        }
    }
}
