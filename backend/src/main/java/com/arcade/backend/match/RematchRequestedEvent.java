package com.arcade.backend.match;

import java.time.Instant;
import java.util.UUID;

public record RematchRequestedEvent(
    String type, UUID matchId, String requesterId, Instant expiresAt) {}
