package com.arcade.backend.leaderboard;

/** One row of the leaderboard. Rank 1 is the best player. */
public record LeaderboardEntry(
    int rank, long userId, String displayName, int wins, int losses, int draws, int gamesPlayed) {}
