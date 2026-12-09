// Kronyka Phase-1 baseline scenarios (open model). Local proxy of task C1.
// k6 run -e SCEN=read -e RATE=500 k6_baseline.js
//   SCEN = read | login | mixed_auth | dutch_flash | commit
import http from 'k6/http';
import crypto from 'k6/crypto';
import { check, sleep } from 'k6';
import { Trend, Counter } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://localhost:8888/api';
// Setup (registration/login of test users) goes straight to the app: the gateway rate limit and
// the BCrypt bulkhead are under test, not the fixture.
const SETUP_BASE = __ENV.SETUP_BASE_URL || 'http://localhost:8888/api';
const SCEN = __ENV.SCEN || 'read';
const RATE = parseInt(__ENV.RATE || '200');
const DUR = __ENV.DURATION || '30s';
const USERS = parseInt(__ENV.USERS || '200');
const JSONH = { headers: { 'Content-Type': 'application/json' } };

const readRt = new Trend('read_rt', true);
const listRt = new Trend('list_rt', true);
const detailRt = new Trend('detail_rt', true);
const priceRt = new Trend('price_rt', true);
const loginRt = new Trend('login_rt', true);
const buyRt = new Trend('buy_rt', true);
const commitRt = new Trend('commit_rt', true);
const buyStatus = new Counter('buy_status');
const buy200 = new Counter('buy_200');
const buy409 = new Counter('buy_409');
const buyOther = new Counter('buy_other');
const loginTotal = new Counter('login_total');
const login200 = new Counter('login_200');
const login429 = new Counter('login_429');
const login503 = new Counter('login_503');
const loginOther = new Counter('login_other');

const readScenario = (rate) => ({
  executor: 'constant-arrival-rate', exec: 'read', rate, timeUnit: '1s', duration: DUR,
  preAllocatedVUs: 200, maxVUs: 2000,
});

const scenarios = {
  read: { read: readScenario(RATE) },
  login: {
    login: { executor: 'constant-arrival-rate', exec: 'login', rate: RATE, timeUnit: '1s', duration: DUR, preAllocatedVUs: 200, maxVUs: 2000 },
  },
  mixed_auth: {
    read: readScenario(300),
    login: { executor: 'constant-arrival-rate', exec: 'login', rate: RATE, timeUnit: '1s', duration: DUR, preAllocatedVUs: 200, maxVUs: 2000 },
  },
  dutch_flash: {
    read: readScenario(300),
    flash: { executor: 'per-vu-iterations', exec: 'flash', vus: USERS, iterations: 1, startTime: '10s', maxDuration: '30s' },
  },
  price: {
    price: { executor: 'constant-arrival-rate', exec: 'pricePoll', rate: RATE, timeUnit: '1s', duration: DUR, preAllocatedVUs: 200, maxVUs: 2000 },
  },
  reveal_burst: {
    reveal: { executor: 'per-vu-iterations', exec: 'revealOnce', vus: USERS, iterations: 1, maxDuration: '120s' },
  },
  detail_hot: {
    detail: { executor: 'constant-arrival-rate', exec: 'detailHot', rate: RATE, timeUnit: '1s', duration: DUR, preAllocatedVUs: 200, maxVUs: 2000 },
  },
  flash_only: {
    flash: { executor: 'per-vu-iterations', exec: 'flash', vus: USERS, iterations: 1, startTime: '2s', maxDuration: '30s' },
  },
  commit: {
    commit: { executor: 'constant-arrival-rate', exec: 'commit', rate: RATE, timeUnit: '1s', duration: DUR, preAllocatedVUs: 200, maxVUs: 2000 },
  },
};

export const options = {
  scenarios: scenarios[SCEN],
  setupTimeout: '300s',
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
  thresholds: {}, // reporting only
};

function iso(ms) { return new Date(ms).toISOString(); }

function batchWithRetry(requests) {
  // Retry 429/503 (rate limit, bulkhead) a few times; return the final responses.
  let out = http.batch(requests);
  for (let attempt = 0; attempt < 8; attempt++) {
    const retry = out.map((r, i) => (r.status === 429 || r.status === 503 ? i : -1)).filter((i) => i >= 0);
    if (retry.length === 0) break;
    sleep(1);
    const again = http.batch(retry.map((i) => requests[i]));
    retry.forEach((idx, k) => { out[idx] = again[k]; });
  }
  return out;
}

function assertResponses(responses, expectedStatus, operation) {
  const bad = responses.findIndex((response) => response.status !== expectedStatus);
  if (bad >= 0) {
    throw new Error(`${operation} request ${bad} returned HTTP ${responses[bad].status}; check the setup URL, rate limits and app logs`);
  }
}

export function setup() {
  const stamp = Date.now();
  const users = [];
  for (let i = 0; i < USERS; i += 10) {
    const regs = [];
    for (let j = i; j < Math.min(i + 10, USERS); j++) {
      const u = `bench_${stamp}_${j}`;
      users.push(u);
      regs.push(['POST', `${SETUP_BASE}/auth/register`, JSON.stringify({ username: u, password: 'Passw0rd!', full_name: u }), JSONH]);
    }
    assertResponses(batchWithRetry(regs), 201, 'register');
  }
  const tokens = [];
  for (let i = 0; i < users.length; i += 10) {
    const logins = users.slice(i, i + 10).map((u) => ['POST', `${SETUP_BASE}/auth/login`, JSON.stringify({ username: u, password: 'Passw0rd!' }), JSONH]);
    const responses = batchWithRetry(logins);
    assertResponses(responses, 200, 'login');
    responses.forEach((r) => {
      const token = r.json('result.access_token');
      if (!token) throw new Error('Setup login returned no access token');
      tokens.push(token);
    });
  }
  const seller = tokens[0];
  const auth = (t) => ({ headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${t}` } });
  // ids for detail/price reads
  const list = http.get(`${SETUP_BASE}/auctions?page=0&size=100`).json('result.items') || [];
  const ids = list.map((a) => a.auction_id);
  const dutchIds = (http.get(`${SETUP_BASE}/auctions?type=DUTCH&page=0&size=100`).json('result.items') || []).map((a) => a.auction_id);
  if (ids.length === 0 || dutchIds.length === 0) {
    throw new Error('Benchmark setup requires seeded Vickrey and Dutch auctions; seed the database before running k6');
  }
  let flashId = null, vickId = null;
  if (SCEN === 'dutch_flash' || SCEN === 'flash_only') {
    flashId = http.post(`${SETUP_BASE}/auctions/dutch`, JSON.stringify({
      title: 'FLASH', start_price: 1000000, floor_price: 1000, step_decrement: 1000, step_interval_seconds: 60,
      start_time: iso(Date.now() - 1000), end_time: iso(Date.now() + 3600e3),
    }), auth(seller)).json('result.auction_id');
    if (!flashId) throw new Error('Could not create the flash-sale Dutch auction');
  }
  if (SCEN === 'commit') {
    vickId = http.post(`${SETUP_BASE}/auctions`, JSON.stringify({
      title: 'BURST', reserve_price: 100, start_time: iso(Date.now() - 1000),
      commit_end_time: iso(Date.now() + 3600e3), reveal_end_time: iso(Date.now() + 7200e3),
    }), auth(seller)).json('result.auction_id');
    if (!vickId) throw new Error('Could not create the Vickrey commit benchmark auction');
  }
  let revealAuction = null, commitEndMs = 0;
  if (SCEN === 'reveal_burst') {
    commitEndMs = Date.now() + 20000;   // all commits below must land before this
    revealAuction = http.post(`${SETUP_BASE}/auctions`, JSON.stringify({
      title: 'REVEAL BURST', reserve_price: 100, start_time: iso(Date.now() - 1000),
      commit_end_time: iso(commitEndMs), reveal_end_time: iso(commitEndMs + 120000),
    }), auth(seller)).json('result.auction_id');
    for (let i = 1; i < tokens.length; i += 50) {
      const reqs = [];
      for (let j = i; j < Math.min(i + 50, tokens.length); j++) {
        const salt = `reveal-salt-${j}-0123456789`;
        reqs.push(['POST', `${SETUP_BASE}/auctions/${revealAuction}/commit`,
          JSON.stringify({ blind_hash: crypto.sha256(`${100 + j}_${salt}`, 'hex'), lockup_deposit: 100000 }),
          { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${tokens[j]}` } }]);
      }
      batchWithRetry(reqs);
    }
  }
  return { users, tokens, ids, dutchIds, flashId, vickId, revealAuction, commitEndMs };
}

export function read(d) {
  const x = Math.random();
  let r;
  if (x < 0.7) r = http.get(`${BASE}/auctions?page=${Math.floor(Math.random() * 10)}&size=20`, { tags: { name: 'list' } });
  else if (x < 0.9) r = http.get(`${BASE}/auctions/${d.ids[Math.floor(Math.random() * d.ids.length)]}`, { tags: { name: 'detail' } });
  else r = http.get(`${BASE}/auctions/${d.dutchIds[Math.floor(Math.random() * d.dutchIds.length)]}/price`, { tags: { name: 'price' } });
  readRt.add(r.timings.duration);
  (x < 0.7 ? listRt : x < 0.9 ? detailRt : priceRt).add(r.timings.duration);
  check(r, { 'read 200': (res) => res.status === 200 });
}

export function login(d) {
  const i = Math.floor(Math.random() * d.users.length);
  const r = http.post(`${BASE}/auth/login`, JSON.stringify({ username: d.users[i], password: 'Passw0rd!' }), JSONH);
  loginRt.add(r.timings.duration);
  loginTotal.add(1);
  if (r.status === 200) login200.add(1);
  else if (r.status === 429) login429.add(1);
  else if (r.status === 503) login503.add(1);
  else loginOther.add(1);
  check(r, { 'login 200': (res) => res.status === 200 });
}

export function flash(d) {
  const t = d.tokens[(__VU % (d.tokens.length - 1)) + 1]; // never the seller
  const r = http.post(`${BASE}/auctions/${d.flashId}/buy-dutch`, null, { headers: { Authorization: `Bearer ${t}` } });
  buyRt.add(r.timings.duration);
  if (r.status === 200) buy200.add(1); else if (r.status === 409) buy409.add(1); else buyOther.add(1);
}

export function commit(d) {
  const t = d.tokens[(Math.floor(Math.random() * (d.tokens.length - 1))) + 1];
  const h = crypto.sha256(`500_salt${Math.random()}`, 'hex');
  const r = http.post(`${BASE}/auctions/${d.vickId}/commit`, JSON.stringify({ blind_hash: h, lockup_deposit: 500 }),
    { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${t}` } });
  commitRt.add(r.timings.duration);
  check(r, { 'commit 201': (res) => res.status === 201 });
}

const pricePollRt = new Trend('price_poll_rt', true);
export function pricePoll(d) {
  // Many clients polling the SAME auction (the hot Dutch item): best case for the gateway cache.
  const r = http.get(`${BASE}/auctions/${d.dutchIds[0]}/price`, { tags: { name: 'price_poll' } });
  pricePollRt.add(r.timings.duration);
  check(r, { 'price 200': (res) => res.status === 200 });
}

const revealRt = new Trend('reveal_rt', true);
const reveal200 = new Counter('reveal_200');
const revealOther = new Counter('reveal_other');
export function revealOnce(d) {
  // Every VU (one bidder each) waits for the end of the commit phase, then all reveal at once.
  const j = __VU;                        // token index (0 is the seller)
  if (j >= d.tokens.length) return;
  const wait = (d.commitEndMs - Date.now()) / 1000 + 0.3;
  if (wait > 0) sleep(wait);
  const r = http.post(`${BASE}/auctions/${d.revealAuction}/reveal`,
    JSON.stringify({ actual_bid: 100 + j, secret_salt: `reveal-salt-${j}-0123456789` }),
    { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${d.tokens[j]}` } });
  revealRt.add(r.timings.duration);
  if (r.status === 200) reveal200.add(1); else revealOther.add(1);
}

const detailHotRt = new Trend('detail_hot_rt', true);
export function detailHot() {
  const r = http.get(`${BASE}/auctions/${__ENV.AUCTION_ID}`, { tags: { name: 'detail_hot' } });
  detailHotRt.add(r.timings.duration);
  check(r, { 'detail 200': (res) => res.status === 200 });
}
