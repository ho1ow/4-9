package example.kronyka.domain.service

import example.kronyka.domain.model.AuctionCursor
import example.kronyka.domain.model.AuctionStatus
import example.kronyka.domain.model.AuctionType
import example.kronyka.domain.model.DutchPriceChangedException
import example.kronyka.domain.model.RevealMismatchException
import example.kronyka.domain.model.UnauthorizedAuctionActionException
import example.kronyka.domain.model.VickreyAuction
import example.kronyka.domain.repository.FakeAuctionRepository
import example.kronyka.domain.repository.FakeVickreyBidRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class Phase2DomainSpec : FunSpec({
    val auctions = FakeAuctionRepository()
    val bids = FakeVickreyBidRepository()
    val vickrey = VickreyAuctionService(auctions, bids)
    val dutch = DutchAuctionService(auctions, DutchPriceCalculator())

    beforeTest { auctions.clear(); bids.clear() }

    fun openVickrey(sellerId: Uuid): VickreyAuction {
        val now = Clock.System.now()
        return vickrey.createVickreyAuction(sellerId, "v", now, 100, now + 1.hours, now + 2.hours)
    }

    test("B3/V2: the seller cannot commit a bid on their own auction") {
        val seller = Uuid.random()
        val auction = openVickrey(seller)
        shouldThrow<UnauthorizedAuctionActionException> {
            vickrey.commitBid(auction.id, seller, "a".repeat(64), 500)
        }
    }

    test("A3/V28: commit returns the persisted bid id on re-commit") {
        val auction = openVickrey(Uuid.random())
        val bidder = Uuid.random()
        val first = vickrey.commitBid(auction.id, bidder, "a".repeat(64), 500)
        val second = vickrey.commitBid(auction.id, bidder, "b".repeat(64), 600)
        second.id shouldBe first.id
        second.blindHash shouldBe "b".repeat(64)
    }

    test("A8: settling twice is a no-op the second time (conditional update)") {
        val now = Clock.System.now()
        val auction = VickreyAuction(
            id = Uuid.random(), sellerId = Uuid.random(), title = "past", type = AuctionType.VICKREY,
            status = AuctionStatus.COMMIT, startTime = now - 3.hours, endTime = now - 1.hours, version = 0,
            createdAt = now - 3.hours, reservePrice = 100, commitEndTime = now - 2.hours, revealEndTime = now - 1.hours,
        )
        auctions.save(auction)
        vickrey.settle(auction).shouldNotBeNull()
        vickrey.settle(auction).shouldBeNull()
        auctions.findById(auction.id)!!.status shouldBe AuctionStatus.SETTLED
    }

    test("V23: revealing a bid above the deposit explains why") {
        val now = Clock.System.now()
        val auction = VickreyAuction(
            id = Uuid.random(), sellerId = Uuid.random(), title = "reveal", type = AuctionType.VICKREY,
            status = AuctionStatus.COMMIT, startTime = now - 2.hours, endTime = now + 1.hours, version = 0,
            createdAt = now - 2.hours, reservePrice = 100, commitEndTime = now - 1.minutes, revealEndTime = now + 1.hours,
        )
        auctions.save(auction)
        val bidder = Uuid.random()
        bids.upsert(
            example.kronyka.domain.model.VickreyBid(
                id = Uuid.random(), auctionId = auction.id, bidderId = bidder,
                blindHash = "a".repeat(64), lockupDeposit = 100, createdAt = now - 90.minutes,
            )
        )
        shouldThrow<RevealMismatchException> {
            vickrey.revealBid(auction.id, bidder, 1_000, "salt-0123456789abcdef")
        }.message!! shouldContain "deposit"
    }

    test("A9: buy-now refuses when the current price is above max_price") {
        val now = Clock.System.now()
        val auction = dutch.createDutchAuction(Uuid.random(), "d", 1_000, 10, 1, 60, now - 1.minutes, now + 1.hours)
        shouldThrow<DutchPriceChangedException> {
            dutch.buyNow(auction.id, Uuid.random(), maxPrice = 1)
        }
        dutch.buyNow(auction.id, Uuid.random(), maxPrice = 1_000).status shouldBe AuctionStatus.SOLD
    }

    test("A4: keyset cursor round-trips and rejects garbage") {
        val cursor = AuctionCursor(Clock.System.now(), Uuid.random())
        val decoded = AuctionCursor.decode(cursor.encode())
        decoded.id shouldBe cursor.id
        decoded.createdAt.toEpochMilliseconds() shouldBe cursor.createdAt.toEpochMilliseconds()
        shouldThrow<IllegalArgumentException> { AuctionCursor.decode("nope") }
    }

    test("C5: purchase outcomes survive the queue round-trip as the same domain exceptions") {
        val conflict = example.kronyka.domain.port.DutchPurchaseOutcome.of(
            example.kronyka.domain.model.DutchPurchaseConflictException("sold")
        )
        shouldThrow<example.kronyka.domain.model.DutchPurchaseConflictException> { conflict.orThrow() }
        val price = example.kronyka.domain.port.DutchPurchaseOutcome.of(DutchPriceChangedException("too high"))
        shouldThrow<DutchPriceChangedException> { price.orThrow() }
        val state = example.kronyka.domain.port.DutchPurchaseOutcome.of(
            example.kronyka.domain.model.InvalidAuctionStateException("Seller cannot buy their own auction")
        )
        shouldThrow<example.kronyka.domain.model.InvalidAuctionStateException> { state.orThrow() }
    }

    test("A8: price quote says when the price changes next and stops at the floor") {
        val calc = DutchPriceCalculator()
        val start = Clock.System.now() - 90.minutes
        // 1000 -> -100 every 60 s, floor 700: steps at +60 s, +120 s, +180 s (floor reached)
        val t0 = start + 30.seconds
        calc.nextChangeAt(1000, 700, 100, 60, start, start + 2.hours, t0) shouldBe start + 60.seconds
        calc.nextChangeAt(1000, 700, 100, 60, start, start + 2.hours, start + 200.seconds).shouldBeNull()
        // next step after the end of the auction: no further change
        calc.nextChangeAt(1000, 700, 100, 60, start, start + 50.seconds, t0).shouldBeNull()
    }

    test("A8: quote of an open auction is ACTIVE with a next change time") {
        val now = Clock.System.now()
        val a = dutch.createDutchAuction(Uuid.random(), "q", 1_000, 10, 10, 60, now - 1.minutes, now + 1.hours)
        val quote = dutch.getPriceQuote(a.id)
        quote.status shouldBe AuctionStatus.ACTIVE
        quote.nextChangeAt.shouldNotBeNull()
    }

    test("Race 3: deadlines are judged with the database clock, not the application clock") {
        val now = Clock.System.now()
        val auction = openVickrey(Uuid.random())            // commit phase ends at now + 1 h
        val dbAfterDeadline = object : example.kronyka.domain.repository.AuctionRepository by auctions {
            override fun databaseNow() = auction.commitEndTime + 1.seconds
        }
        val skewed = VickreyAuctionService(dbAfterDeadline, bids)
        // App clock says "commit phase", the database says the deadline has passed: rejected.
        shouldThrow<example.kronyka.domain.model.InvalidAuctionStateException> {
            skewed.commitBid(auction.id, Uuid.random(), "c".repeat(64), 500)
        }
        now shouldBe now
    }
})
