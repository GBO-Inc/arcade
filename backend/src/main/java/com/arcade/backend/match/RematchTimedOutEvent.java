package com.arcade.backend.match;

import java.util.UUID;

public record RematchTimedOutEvent(String type, UUID matchId, String reason) {}
