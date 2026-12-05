import type { GameType, LeaderboardResponse } from '../contract';
import { apiClient } from './client';

export type { LeaderboardEntry, LeaderboardResponse } from '../contract';

export function getLeaderboard(game: GameType = 'TIC_TAC_TOE', limit = 20) {
  return apiClient.get<LeaderboardResponse>(
    `/api/leaderboard?game=${game}&limit=${limit}`,
  );
}
