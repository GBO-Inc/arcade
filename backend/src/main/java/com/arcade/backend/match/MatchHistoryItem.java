package com.arcade.backend.match;

import com.arcade.backend.lobby.GameType;
import java.time.Instant;
import java.util.UUID;

/**
 * One row of the caller's match history, seen from the caller's side: {@code outcome} is what the
 * match meant for the caller. The opponent fields are null only if the opponent row is missing.
 */
public record MatchHistoryItem(
    UUID matchId,
    GameType game,
    PlayerOutcome outcome,
    MatchEndReason result,
    Long opponentId,
    String opponentName,
    Instant finishedAt,
    int moveCount) {}
