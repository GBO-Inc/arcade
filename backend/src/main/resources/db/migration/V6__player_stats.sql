-- Running win/loss/draw totals per player and game, kept up to date when a match is saved so the
-- leaderboard never has to aggregate the matches table.
CREATE TABLE player_stats (
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    game VARCHAR(30) NOT NULL,
    wins INTEGER NOT NULL DEFAULT 0 CHECK (wins >= 0),
    losses INTEGER NOT NULL DEFAULT 0 CHECK (losses >= 0),
    draws INTEGER NOT NULL DEFAULT 0 CHECK (draws >= 0),
    games_played INTEGER NOT NULL DEFAULT 0 CHECK (games_played >= 0),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT player_stats_user_game_key UNIQUE (user_id, game)
);

-- Matches the leaderboard order: most wins first, then fewest losses.
CREATE INDEX player_stats_leaderboard_idx ON player_stats (game, wins DESC, losses ASC);
