package com.arcade.backend.match;

import com.arcade.backend.lobby.GameType;
import java.util.UUID;

public record RematchStartedEvent(String type, UUID oldMatchId, UUID newMatchId, GameType game) {}
