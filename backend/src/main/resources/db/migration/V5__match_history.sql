-- Finished matches. Live matches stay in memory; a row is written once, when the match ends.
CREATE TABLE matches (
    id UUID PRIMARY KEY,
    game VARCHAR(30) NOT NULL,
    status VARCHAR(10) NOT NULL CHECK (status IN ('FINISHED', 'ABANDONED')),
    result VARCHAR(10) NOT NULL
        CHECK (result IN ('WIN', 'DRAW', 'RESIGNED', 'TIMEOUT', 'ABANDONED')),
    -- Null when the match was abandoned before both players connected.
    started_at TIMESTAMP WITH TIME ZONE,
    finished_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX matches_finished_at_idx ON matches (finished_at DESC);

-- Seat 0 is the player who moved first.
CREATE TABLE match_players (
    match_id UUID NOT NULL REFERENCES matches (id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users (id),
    seat SMALLINT NOT NULL CHECK (seat >= 0),
    outcome VARCHAR(10) NOT NULL CHECK (outcome IN ('WIN', 'LOSS', 'DRAW', 'ABANDONED')),
    PRIMARY KEY (match_id, seat),
    CONSTRAINT match_players_match_user_key UNIQUE (match_id, user_id)
);

CREATE INDEX match_players_user_idx ON match_players (user_id, match_id);

CREATE TABLE match_moves (
    match_id UUID NOT NULL REFERENCES matches (id) ON DELETE CASCADE,
    move_number INTEGER NOT NULL CHECK (move_number >= 1),
    player_id BIGINT NOT NULL REFERENCES users (id),
    payload JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (match_id, move_number)
);
