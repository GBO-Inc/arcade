package com.arcade.backend.match;

import java.util.List;

/** One page of the caller's match history. {@code page} starts at 0. */
public record MatchHistoryPage(
    List<MatchHistoryItem> items, int page, int size, long totalItems, int totalPages) {}
