-- Baseline schema (Phase 2, task 4.2). Generated from the schema that Exposed `generate-ddl`
-- produced, made idempotent so it applies both to a fresh database and to one created earlier
-- by `generate-ddl` (Flyway baseline-version 0 + baseline-on-migrate).

CREATE TABLE IF NOT EXISTS users (
    id            uuid PRIMARY KEY,
    username      varchar(50)  NOT NULL CONSTRAINT users_username_unique UNIQUE,
    password_hash varchar(100) NOT NULL,
    full_name     varchar(100) NOT NULL,
    created_at    timestamp    NOT NULL
);

CREATE TABLE IF NOT EXISTS auction (
    id                    uuid PRIMARY KEY,
    seller_id             uuid         NOT NULL CONSTRAINT fk_auction_seller_id__id REFERENCES users (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    title                 varchar(255) NOT NULL,
    "type"                varchar(10)  NOT NULL,
    status                varchar(20)  NOT NULL,
    start_price           bigint,
    floor_price           bigint,
    step_decrement        bigint,
    step_interval_seconds bigint,
    reserve_price         bigint,
    start_time            timestamp    NOT NULL,
    commit_end_time       timestamp,
    reveal_end_time       timestamp,
    end_time              timestamp    NOT NULL,
    winner_id             uuid CONSTRAINT fk_auction_winner_id__id REFERENCES users (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    second_bidder_id      uuid CONSTRAINT fk_auction_second_bidder_id__id REFERENCES users (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    final_price           bigint,
    "version"             bigint       NOT NULL,
    created_at            timestamp    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS vickreybid (
    id             uuid PRIMARY KEY,
    auction_id     uuid        NOT NULL CONSTRAINT fk_vickreybid_auction_id__id REFERENCES auction (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    bidder_id      uuid        NOT NULL CONSTRAINT fk_vickreybid_bidder_id__id REFERENCES users (id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    blind_hash     varchar(64) NOT NULL,
    lockup_deposit bigint      NOT NULL,
    actual_bid     bigint,
    is_revealed    boolean     NOT NULL DEFAULT false,
    created_at     timestamp   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revealed_at    timestamp,
    CONSTRAINT idx_user_bid_unique UNIQUE (auction_id, bidder_id)
);

CREATE TABLE IF NOT EXISTS outbox (
    id           uuid PRIMARY KEY,
    auction_id   uuid        NOT NULL,
    event_type   varchar(40) NOT NULL,
    payload      text        NOT NULL,
    created_at   timestamp   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at timestamp
);

CREATE INDEX IF NOT EXISTS idx_auction_type_status  ON auction ("type", status);
CREATE INDEX IF NOT EXISTS idx_auction_created      ON auction (created_at, id);
CREATE INDEX IF NOT EXISTS idx_auction_type_created ON auction ("type", created_at, id);
CREATE INDEX IF NOT EXISTS idx_auction_settle       ON auction ("type", status, reveal_end_time);
CREATE INDEX IF NOT EXISTS idx_vickrey_bid_settle   ON vickreybid (auction_id, is_revealed, actual_bid);
CREATE INDEX IF NOT EXISTS idx_outbox_pending       ON outbox (published_at, created_at);
