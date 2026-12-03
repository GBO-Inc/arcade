package com.arcade.backend.match;

/** How a stored match ended. RESIGNED and TIMEOUT are written once resign and clocks exist. */
public enum MatchEndReason {
  WIN,
  DRAW,
  RESIGNED,
  TIMEOUT,
  ABANDONED
}
