package com.arcade.backend.match;

import java.util.UUID;

public record RematchDeclinedEvent(String type, UUID matchId, String reason) {}
