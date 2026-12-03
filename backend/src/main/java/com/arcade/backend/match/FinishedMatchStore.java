package com.arcade.backend.match;

import java.util.Optional;
import java.util.UUID;

public interface FinishedMatchStore {
  /** Saves the match with its players and moves in one transaction. */
  void save(FinishedMatch match);

  Optional<FinishedMatch> findById(UUID matchId);
}
