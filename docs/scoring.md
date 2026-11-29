# Live scoring

## Write path (scorer app, offline-first)
1. `POST /api/v1/matches/{id}/toss` once, before the first ball. Allowed for the assigned scorer or an administrator of the host org.
2. `POST /api/v1/matches/{id}/events` with `{"events":[...]}` (1 to 500 events). The device picks `clientEventUuid` for each event and may resend any batch: events already stored are counted in `duplicates` and skipped.
3. The server assigns `seq_no` under the match row lock, so devices never agree on numbers. The response returns `accepted`, `duplicates`, `lastSeqNo`, the live state and any rule `warnings`.
4. A batch is all or nothing. An invalid event rejects the batch with 422 and `events[i]: reason`; the app must fix or drop that event before resending. Rule breaks that umpires may rule on (extra overs, extra wickets, bowler over quota) are warnings, not rejections.
5. `ball_events` is append-only. A correction is an `UNDO` event naming `targetEventUuid`; an undo cannot be undone, score the ball again instead.

Event types: `DELIVERY` (default), `PENALTY`, `INNINGS_END`, `MATCH_END`, `UNDO`. Match status follows the events: first ball LIVE, `INNINGS_END` INNINGS_BREAK, `MATCH_END` COMPLETED. Results, points and the LOCKED state arrive in Phase 5.

## Read path (fans, no login)
- `GET /api/v1/public/matches/{id}/scorecard`: Redis, then the stored projection in `match_scorecards`, never the event table.
- `GET /api/v1/public/matches/{id}/stream`: server-sent events, the current card on connect, then one `scorecard` event per batch, a `ping` comment every 20 s.
- Public endpoints are rate limited per client address (`app.rate-limit.public-per-minute`, default 120); a node accepts at most `app.sse.max-connections` viewers.

## Redis is optional at runtime
Redis holds a 5-minute copy of each card and carries pub/sub between nodes. After 3 consecutive failures it is skipped for 30 s. With Redis down, reads fall back to MySQL and updates are pushed to the viewers connected to the node that took the write; other nodes' viewers catch up on their next read. Config: `REDIS_HOST`, `REDIS_PORT`, `app.redis.enabled`, `app.redis.pubsub.enabled`.

## Outbox
Every accepted batch writes a `SCORECARD_UPDATED` row to `outbox_events` in the same transaction. The poller that drains it arrives in Phase 7.
