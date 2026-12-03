package com.arcade.backend.match;

import java.time.Instant;

/** One accepted move of a live match: who played it, the move itself and when. */
public record PlayedMove<TMove>(String playerId, TMove move, Instant playedAt) {}
