package com.arcade.backend.match;

import java.util.Optional;
import java.util.UUID;

public interface MatchResultStore {
  void save(MatchFinalResult result);

  boolean existsByMatchId(UUID matchId);

  Optional<MatchFinalResult> findByMatchId(UUID matchId);
}
