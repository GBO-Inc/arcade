package com.arcade.backend.match;

import java.util.UUID;

public record RematchCancelledEvent(String type, UUID matchId, String reason) {}
