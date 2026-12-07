# Realtime WebSocket (STOMP) Contract

> **Governance:** Changes to this contract require updating `docs/realtime-contract.md` and `frontend/src/contract/` in the same PR and approval from all three team members before merging.

## 1. Connection & Authentication

- **WebSocket Endpoint:** `ws://<host>/ws`
- **Protocol:** STOMP over WebSocket
- **Authentication:** Clients must send a valid JWT in the STOMP `CONNECT` frame:
  ```text
  Authorization: Bearer <jwt>
  ```
- **Origin Policy:** Handshakes are only accepted from origins listed in `arcade.websocket.allowed-origins`.

### Allowed Destinations
| Direction | Prefix | Description |
| --- | --- | --- |
| Client -> Server | `/app/**` | Routed to server `@MessageMapping` handlers. Direct sends to `/topic/**` or `/queue/**` are rejected. |
| Server -> Clients | `/topic/**` | Broadcast messages delivered to all subscribers of the topic. |
| Server -> Client | `/user/queue/**` | Private messages delivered only to the authenticated user's session. Raw `/queue/**` and `/user/{name}/**` subscriptions are rejected. |

### Message Summary
| Message | Destination | Direction | Payload Type |
| --- | --- | --- | --- |
| Echo request | `/app/echo`, `/app/echo/private` | Client -> Server | `EchoRequest` |
| Echo response | `/topic/echo`, `/user/queue/echo` | Server -> Client | `EchoResponse` |
| Room event | `/topic/rooms/{id}` | Server -> Client | `RoomEvent` (`ROOM_UPDATED`, `MATCH_STARTED`, `ROOM_CLOSED`) |
| Match state | `/topic/matches/{matchId}` | Server -> Client | `MatchStateResponse` |
| Submit move | `/app/match/{id}/move` | Client -> Server | `MatchMoveRequest` |
| Move applied broadcast | `/topic/matches/{matchId}` | Server -> Client | `MatchMoveEvent` |
| Match final result | `/topic/matches/{matchId}`, `/user/queue/match-result` | Server -> Client | `MatchFinalResult` |
| Error | `/user/queue/errors` | Server -> Client | `ErrorMessage` |
| Send chat (planned, SCRUM-46) | `/app/match/{id}/chat` | Client -> Server | `ChatSendRequest` |
| Chat broadcast (planned, SCRUM-46) | `/topic/matches/{matchId}/chat` | Server -> Client | `ChatMessage` |
| Clock update (planned, SCRUM-56) | `/topic/matches/{matchId}/clock` | Server -> Client | `ClockUpdate` |
| Room list invalidation | `/topic/rooms` | Server -> Client | `RoomListChangedEvent` |
---

## 2. Echo

A connection check. `/app/echo` answers every subscriber of `/topic/echo`; `/app/echo/private`
answers only the sender on `/user/queue/echo`.

### 2.1 Echo Request (Client -> Server)
- **Destination:** `/app/echo` or `/app/echo/private`
- **Payload (`EchoRequest`):**

<!-- type: EchoRequest -->
```json
{
  "content": "ping"
}
```

### 2.2 Echo Response (Server -> Client)
- **Destination:** `/topic/echo` or `/user/queue/echo`
- **Payload (`EchoResponse`):** `sender` is the authenticated user id.

<!-- type: EchoResponse -->
```json
{
  "sender": "7",
  "content": "ping"
}
```

---

## 3. Waiting Room

Players in a room wait for each other here. A match is created only when the room is full and
every player is ready; joining a room does not create one.

### 3.1 REST

All requests need `Authorization: Bearer <jwt>`. Errors use the `ErrorResponse` body.

| Request | Response | Notes |
| --- | --- | --- |
| `GET /api/rooms/{id}` | `200` `RoomDetail` | Members only. The waiting room loads this first and again after a reconnect. |
| `POST /api/rooms/{id}/ready` with `{"ready": true \| false}` | `200` `RoomDetail` | Members only. `ready: true` needs a full room. |
| `POST /api/rooms/{id}/close` | `204` | Creator only. Empties and closes the room. |

`RoomDetail.seats` lists the players in join order; an empty seat is simply absent
(`capacity - seats.length`). `matchId` is `null` until the room has started (`status` `STARTED`),
then holds the match UUID, so a client that missed `MATCH_STARTED` still finds its match.

| Status | Trigger |
| --- | --- |
| `400` | `ready` is missing. |
| `403` | `GET`: the user is not in the room. `close`: the user is not the creator. |
| `404` | The room does not exist or is closed. `ready`: the user is not in the room. |
| `409` | `ready: true` while the room is not full, or the room has already started. |

`POST /api/rooms/{id}/leave` also sets every remaining player back to not ready.

### 3.2 Room Events (Server -> Room Members)
- **Destination:** `/topic/rooms/{id}`. Published only after the change is committed.
- **Payload (`RoomEvent`):** one of the three shapes below, told apart by `type`. Events can arrive
  slightly out of order across rapid changes; clients treat `ROOM_UPDATED` as a snapshot and may
  refetch `GET /api/rooms/{id}` to be sure.

`ROOM_UPDATED`: someone joined, left or changed their ready state. `room` is a `RoomDetail`.

<!-- type: RoomUpdatedEvent -->
```json
{
  "type": "ROOM_UPDATED",
  "room": {
    "id": 42,
    "code": "ABC234",
    "gameType": "TIC_TAC_TOE",
    "status": "FULL",
    "creatorId": 7,
    "capacity": 2,
    "matchId": null,
    "seats": [
      { "userId": 7, "displayName": "Alice", "avatarColour": "#EF4444", "ready": true },
      { "userId": 9, "displayName": "Bob", "avatarColour": null, "ready": false }
    ]
  }
}
```

`MATCH_STARTED`: the room was full and the last player became ready. Sent once; players then
open `/match/{matchId}`.

<!-- type: MatchStartedEvent -->
```json
{
  "type": "MATCH_STARTED",
  "matchId": "550e8400-e29b-41d4-a716-446655440000"
}
```

`ROOM_CLOSED`: the creator closed the room.

<!-- type: RoomClosedEvent -->
```json
{
  "type": "ROOM_CLOSED"
}
```

---

## 4. Match State & Move Pipeline

### 4.1 Match State Snapshot (Server -> Both Players)
- **Destination:** `/topic/matches/{matchId}`
- **Trigger:** Published every time a player subscribes to the match topic (connect, page reload,
  reconnect) and every time a player's connection drops. Both players receive it, so the
  opponent learns about the disconnect or the return.
- **Payload (`MatchStateResponse`):**

<!-- type: MatchStateResponse -->
```json
{
  "matchId": "550e8400-e29b-41d4-a716-446655440000",
  "roomId": 42,
  "gameType": "TIC_TAC_TOE",
  "status": "IN_PROGRESS",
  "players": ["player-1", "player-2"],
  "connectedPlayers": ["player-1"],
  "currentTurnPlayerId": "player-1",
  "state": {
    "board": [
      [null, null, null],
      [null, null, null],
      [null, null, null]
    ],
    "xPlayer": "player-1",
    "oPlayer": "player-2",
    "currentPlayer": "player-1"
  },
  "moveCount": 0
}
```

| Field | Type | Description |
| --- | --- | --- |
| `connectedPlayers` | `string[]` | Players with an open connection to the match. A player missing here is shown to the opponent as disconnected. |

A snapshot can arrive after a move event with a higher `moveCount`. Clients keep the newer board
and take only `connectedPlayers` from the older snapshot.

**Disconnects.** A player who stays disconnected for the grace period
(`arcade.match.disconnect-timeout`, default 60 seconds) loses: the match ends as `ABANDONED` and
the final result (4.4) has `outcome` `WIN`, the opponent as `winnerId` and the reason
`Opponent disconnected`. If neither player is connected when the grace period ends, the outcome is
`ABANDONED` with no winner. Reconnecting within the grace period cancels it.

---

### 4.2 Submit a Move (Client -> Server)
- **Destination:** `/app/match/{id}/move`
- **Path Variable:** `id` — Match UUID.
- **Payload (`MatchMoveRequest`):** Game-specific JSON move object (`TicTacToeMove` for `TIC_TAC_TOE`, `DummyMove` for `CONNECT_FOUR` / `CHECKERS`).

**Server Processing Order:**
1. Authenticate the STOMP session (`Principal`).
2. Verify the match exists and deserialize the move for its game type.
3. Verify the authenticated player belongs to the match.
4. Verify the match is not finished and is `IN_PROGRESS`.
5. Verify it is the player's turn.
6. Validate and apply the move via the game's `GameEngine`.
7. Broadcast the updated state + applied move to both players. If the move ends the game, finalize the match and publish the final result.

**Move payload per game type:**

| `gameType` | Move | Example |
| --- | --- | --- |
| `TIC_TAC_TOE` | `TicTacToeMove`: zero-based `row` and `col` (0-2) | `{"row": 1, "col": 2}` |
| `CONNECT_FOUR`, `CHECKERS` | `DummyMove` placeholder until their engines exist | `{"playerId": "player-1"}` |
<!-- type: MatchMoveRequest -->
```json
{
  "row": 0,
  "col": 2
}
```

---

### 4.3 Move Applied Broadcast (Server -> Both Players)
- **Destination:** `/topic/matches/{matchId}`
- **Trigger:** Published after every valid move is applied.
- **Payload (`MatchMoveEvent`):**

<!-- type: MatchMoveEvent -->
```json
{
  "match": {
    "matchId": "550e8400-e29b-41d4-a716-446655440000",
    "roomId": 42,
    "gameType": "TIC_TAC_TOE",
    "status": "IN_PROGRESS",
    "players": ["player-1", "player-2"],
    "currentTurnPlayerId": "player-2",
    "state": {
      "board": [
        [null, null, "X"],
        [null, null, null],
        [null, null, null]
      ],
      "xPlayer": "player-1",
      "oPlayer": "player-2",
      "currentPlayer": "player-2"
    },
    "moveCount": 1
  },
  "move": {
    "row": 0,
    "col": 2
  },
  "movedBy": "player-1"
}
```

| Field | Type | Description |
| --- | --- | --- |
| `match` | `MatchStateResponse` | Full updated match snapshot after applying the move. |
| `move` | `MatchMoveRequest` | The move payload that was just applied. |
| `movedBy` | `string` | ID of the player who submitted the move. |

---

### 4.4 Match Final Result (Server -> Both Players)
- **Destinations:**
  - `/user/queue/match-result` (sent individually to each participant)
  - `/topic/matches/{matchId}` (broadcast to match subscribers)
- **Trigger:** Published at most once when a match reaches a terminal state (`FINISHED` or `ABANDONED`).
- **Payload (`MatchFinalResult`):**

<!-- type: MatchFinalResult -->
```json
{
  "matchId": "550e8400-e29b-41d4-a716-446655440000",
  "roomId": 42,
  "gameType": "TIC_TAC_TOE",
  "players": ["player-1", "player-2"],
  "outcome": "WIN",
  "winnerId": "player-1",
  "reason": "Game completed"
}
```

| Field | Type | Description |
| --- | --- | --- |
| `outcome` | `string` | One of `WIN`, `DRAW`, `ABANDONED`. |
| `winnerId` | `string \| null` | Winner's player ID when `outcome` is `WIN`; otherwise `null`. |
| `reason` | `string` | Human-readable reason for match termination. |

## 5. Lobby Room List Invalidation

When a room is created, joined, or left successfully, the server broadcasts an invalidation
event. Clients should refetch `GET /api/rooms` to obtain the authoritative list of open rooms.

- **Destination:** `/topic/rooms`
- **Payload (`RoomListChangedEvent`):**

<!-- type: RoomListChangedEvent -->
```json
{
  "type": "ROOM_LIST_CHANGED"
}
```

The event is broadcast after the corresponding room operation succeeds. It contains no room
snapshot; clients use the REST list endpoint for current room data. Closing a room by its
creator publishes it too.

---

## 6. Error Handling (Server -> Sender Only)

When a move is rejected, **the match state remains unchanged**, no broadcast is sent to `/topic/matches/{matchId}`, and a private error message is sent **only to the sender**.

- **Destination:** `/user/queue/errors`
- **Payload (`ErrorMessage`):**

<!-- type: ErrorMessage -->
```json
{
  "code": "NOT_YOUR_TURN",
  "message": "Not your turn",
  "matchId": "550e8400-e29b-41d4-a716-446655440000"
}
```

| Field | Type | Description |
| --- | --- | --- |
| `code` | `string` | Machine-readable error code. |
| `message` | `string` | Human-readable error description. |
| `matchId` | `UUID \| null` | The match the rejected move was sent to, if applicable. |

### Error Codes
| `code` | Trigger |
| --- | --- |
| `MATCH_NOT_FOUND` | No live or finished match exists with the given ID. |
| `NOT_PARTICIPANT` | Authenticated user is not one of the two players in the match. |
| `MATCH_NOT_IN_PROGRESS` | Match is still `WAITING` for both players to connect. |
| `MATCH_FINISHED` | Match is already `FINISHED` or `ABANDONED`. |
| `NOT_YOUR_TURN` | Move was submitted by a participant when it is the opponent's turn. |
| `INVALID_MOVE` | Move payload is missing/malformed or rejected by the `GameEngine`. |

---

## 7. Chat

> **Planned (SCRUM-46).** Not implemented yet; this is the agreed shape.

### 7.1 Send Chat Message (Client -> Server)
- **Destination:** `/app/match/{id}/chat`
- **Payload (`ChatSendRequest`):**

<!-- type: ChatSendRequest -->
```json
{
  "text": "Good luck!"
}
```

### 7.2 Chat Message Broadcast (Server -> Both Players)
- **Destination:** `/topic/matches/{matchId}/chat`
- **Payload (`ChatMessage`):**

<!-- type: ChatMessage -->
```json
{
  "matchId": "550e8400-e29b-41d4-a716-446655440000",
  "sender": "player-1",
  "text": "Good luck!",
  "sentAt": "2026-11-25T14:01:00Z"
}
```

---

## 8. Clock

> **Planned (SCRUM-56).** Not implemented yet; this is the agreed shape.

### 8.1 Clock Update (Server -> Both Players)
- **Destination:** `/topic/matches/{matchId}/clock`
- **Payload (`ClockUpdate`):**

<!-- type: ClockUpdate -->
```json
{
  "matchId": "550e8400-e29b-41d4-a716-446655440000",
  "activePlayer": "player-1",
  "remainingMs": {
    "player-1": 295000,
    "player-2": 300000
  },
  "serverTime": "2026-11-25T14:01:05Z"
}
```

---

## 9. REST: Load a Match

Used by the match page to load a match before it joins the topic, and to tell "unknown match" from "not your match".

- **Request:** `GET /api/matches/{id}` with `Authorization: Bearer <jwt>`. `id` is the match UUID.
- **Response `200`:** `MatchStateResponse`, the same shape as in section 4.1.
- **Errors** (`ErrorResponse` body, `message` carries the text):

| Status | Trigger |
| --- | --- |
| `401` | Missing or invalid token. |
| `403` | The authenticated user is not one of the two players. |
| `404` | No live match with this ID. Finished matches leave memory, so their result is only delivered on the topic. |

---

## 10. REST: Leaderboard

Totals come from the persistent `player_stats` table, which is updated in the same transaction that saves a finished match. The leaderboard never aggregates the `matches` table.

- **Request:** `GET /api/leaderboard?game=TIC_TAC_TOE&limit=20` with `Authorization: Bearer <jwt>`.
  - `game`: a `GameType`, default `TIC_TAC_TOE`.
  - `limit`: 1 to 100, default 20.
- **Response `200`:** `LeaderboardResponse`.

<!-- type: LeaderboardResponse -->
```json
{
  "game": "TIC_TAC_TOE",
  "entries": [
    { "rank": 1, "userId": 7, "displayName": "Alice", "wins": 4, "losses": 1, "draws": 2, "gamesPlayed": 7 }
  ],
  "me": { "rank": 30, "userId": 8, "displayName": "Bob", "wins": 0, "losses": 3, "draws": 0, "gamesPlayed": 3 }
}
```

- Entries are ordered by wins (most first), then losses (fewest first), then display name. `rank` is the position in that order, so every player has a distinct rank.
- `me` is the caller's own entry, also when the caller is not in `entries`. It is `null` when the caller has no finished games.
- Players with no finished games are not listed.
- A win, loss or draw counts once per finished match. Abandoned matches count for nobody, not even in `gamesPlayed`.
- **Errors** (`ErrorResponse` body): `400` for an unknown `game` or a `limit` outside 1 to 100, `401` for a missing or invalid token.

---

## 11. REST: Match History

Read from the stored `matches`, `match_players` and `match_moves` tables. Only finished matches are listed; live matches stay in memory until they end.

### 11.1 The caller's matches

- **Request:** `GET /api/matches/mine?page=0&size=20&game=TIC_TAC_TOE` with `Authorization: Bearer <jwt>`.
  - `page`: 0 or more, default 0.
  - `size`: 1 or more, default 20. A size above 50 is lowered to 50; the response's `size` shows the size used.
  - `game`: a `GameType`. Leave it out to list every game.
- **Response `200`:** `MatchHistoryPage`.

<!-- type: MatchHistoryPage -->
```json
{
  "items": [
    {
      "matchId": "8b1e2f0c-4d5a-4e6b-9c7d-1a2b3c4d5e6f",
      "game": "TIC_TAC_TOE",
      "outcome": "WIN",
      "result": "WIN",
      "opponentId": 8,
      "opponentName": "Bob",
      "finishedAt": "2026-12-01T12:00:00Z",
      "moveCount": 5
    }
  ],
  "page": 0,
  "size": 20,
  "totalItems": 1,
  "totalPages": 1
}
```

- Items are the caller's own matches only, newest `finishedAt` first.
- `outcome` is what the match meant for the caller (`WIN`, `LOSS`, `DRAW`, `ABANDONED`). `result` is how the match ended (`WIN`, `DRAW`, `RESIGNED`, `TIMEOUT`, `ABANDONED`).
- **Errors** (`ErrorResponse` body): `400` for a negative `page`, a `size` below 1 or an unknown `game`, `401` for a missing or invalid token.

### 11.2 One finished match with its moves

`GET /api/matches/{id}` (section 9) already returns the live state of a match in progress, so a stored match has its own path.

- **Request:** `GET /api/matches/{id}/record` with `Authorization: Bearer <jwt>`.
- **Response `200`:** `MatchRecord`. Players are ordered by seat (seat 0 moved first), moves by `number`, starting at 1. `move` is the game's own move shape, the same as in `MatchMoveRequest`.

<!-- type: MatchRecord -->
```json
{
  "matchId": "8b1e2f0c-4d5a-4e6b-9c7d-1a2b3c4d5e6f",
  "game": "TIC_TAC_TOE",
  "status": "FINISHED",
  "result": "WIN",
  "startedAt": "2026-12-01T11:50:00Z",
  "finishedAt": "2026-12-01T12:00:00Z",
  "players": [
    { "userId": 7, "displayName": "Alice", "seat": 0, "outcome": "WIN" },
    { "userId": 8, "displayName": "Bob", "seat": 1, "outcome": "LOSS" }
  ],
  "moves": [
    { "number": 1, "playerId": 7, "move": { "row": 0, "col": 0 }, "playedAt": "2026-12-01T11:50:05Z" }
  ]
}
```

- `startedAt` is `null` for a match abandoned before both players connected.
- **Errors** (`ErrorResponse` body):

| Status | Trigger |
| --- | --- |
| `401` | Missing or invalid token. |
| `403` | The authenticated user is not one of the players. |
| `404` | No stored match with this ID. A match still in progress is not stored yet. |

---

## 12. Rematch

A rematch belongs to one finished match. Both players must participate; the caller must be the
requester or opponent for the action they send.

| Direction | Destination | Payload |
| --- | --- | --- |
| Client -> Server | `/app/match/{matchId}/rematch/request` | No body |
| Client -> Server | `/app/match/{matchId}/rematch/accept` | No body |
| Client -> Server | `/app/match/{matchId}/rematch/decline` | No body |
| Client -> Server | `/app/match/{matchId}/rematch/cancel` | No body |
| Server -> Client | `/user/queue/rematch` | `RematchEvent` |

The requester is identified as the authenticated STOMP principal. Requests expire after
`arcade.match.rematch-timeout`, defaulting to 30 seconds.

If the opponent sends `request` while the other player's request is still pending, the server
treats it as `accept`, so two players pressing Rematch at the same time get a rematch, not an error.

<!-- type: RematchRequestedEvent -->
```json
{
  "type": "REMATCH_REQUESTED",
  "matchId": "8b1e2f0c-4d5a-4e6b-9c7d-1a2b3c4d5e6f",
  "requesterId": "7",
  "expiresAt": "2026-12-01T12:00:30Z"
}
```

<!-- type: RematchDeclinedEvent -->
```json
{
  "type": "REMATCH_DECLINED",
  "matchId": "8b1e2f0c-4d5a-4e6b-9c7d-1a2b3c4d5e6f",
  "reason": "DECLINED"
}
```

<!-- type: RematchCancelledEvent -->
```json
{
  "type": "REMATCH_CANCELLED",
  "matchId": "8b1e2f0c-4d5a-4e6b-9c7d-1a2b3c4d5e6f",
  "reason": "LEFT"
}
```

<!-- type: RematchTimedOutEvent -->
```json
{
  "type": "REMATCH_TIMED_OUT",
  "matchId": "8b1e2f0c-4d5a-4e6b-9c7d-1a2b3c4d5e6f",
  "reason": "NO_RESPONSE"
}
```

<!-- type: RematchStartedEvent -->
```json
{
  "type": "REMATCH_STARTED",
  "oldMatchId": "8b1e2f0c-4d5a-4e6b-9c7d-1a2b3c4d5e6f",
  "newMatchId": "2f1f6c4e-2e52-46a3-b3ab-0b1266f5e111",
  "game": "TIC_TAC_TOE"
}
```

Acceptance reverses the stored seat order before starting the new match. This swaps the first
player and, for Tic-Tac-Toe, swaps X/O and the initial turn. Both players are sent
`REMATCH_STARTED` and redirect to `/match/{newMatchId}`.

| Status/code | Trigger |
| --- | --- |
| `403 NOT_PARTICIPANT` | The caller did not play in the finished match. |
| `404 MATCH_NOT_FOUND` | The match is unknown or no stored finished match exists. |
| `409 MATCH_STILL_RUNNING` | The rematch action targets a live match. |
| `409 REMATCH_NOT_AVAILABLE` | The request is duplicate, invalid, already started, declined, cancelled, or timed out. |
