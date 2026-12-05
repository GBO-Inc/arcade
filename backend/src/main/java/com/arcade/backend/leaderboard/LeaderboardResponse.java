package com.arcade.backend.leaderboard;

import com.arcade.backend.lobby.GameType;
import java.util.List;

/**
 * The top players of a game, plus the caller's own entry. {@code me} is null when the caller has no
 * finished games; it is set even when the caller is not among {@code entries}.
 */
public record LeaderboardResponse(
    GameType game, List<LeaderboardEntry> entries, LeaderboardEntry me) {}
