import { describe, expect, it } from 'vitest';
import {
  games,
  getGame,
  getGameDisplayName,
  listGames,
  validateGameRegistry,
} from './boardRegistry';

describe('game registry', () => {
  it('has a board component and valid metadata for every registered game', () => {
    expect(listGames()).toHaveLength(Object.keys(games).length);
    expect(() => validateGameRegistry(games)).not.toThrow();

    for (const game of listGames()) {
      expect(game.displayName.trim()).not.toBe('');
      expect(game.rulesSummary.trim()).not.toBe('');
      expect(game.icon).toBeTruthy();
      expect(game.board).toBeDefined();
      expect(game.minPlayers).toBeGreaterThan(0);
      expect(game.maxPlayers).toBeGreaterThanOrEqual(game.minPlayers);
    }
  });

  it('rejects a game entry without a board component', () => {
    expect(() =>
      validateGameRegistry({
        MISSING_BOARD: {
          displayName: 'Missing board',
          rulesSummary: 'Rules are provided.',
          icon: <span>MB</span>,
          minPlayers: 2,
          maxPlayers: 2,
        },
      }),
    ).toThrow('Game "MISSING_BOARD" must have a board component');
  });

  it('rejects a value that is not a board component', () => {
    expect(() =>
      validateGameRegistry({
        INVALID_BOARD: {
          displayName: 'Invalid board',
          rulesSummary: 'Rules are provided.',
          icon: <span>IB</span>,
          board: {},
          minPlayers: 2,
          maxPlayers: 2,
        },
      }),
    ).toThrow('Game "INVALID_BOARD" must have a board component');
  });

  it('looks up registered games and safely labels unknown backend IDs', () => {
    expect(listGames()[0]?.id).toBe('TIC_TAC_TOE');
    expect(listGames()[0]?.displayName).toBe('Tic-Tac-Toe');
    expect(getGame('TIC_TAC_TOE')).toBe(games.TIC_TAC_TOE);
    expect(getGame('CONNECT_FOUR')).toBeUndefined();
    expect(getGameDisplayName('CONNECT_FOUR')).toBe('CONNECT_FOUR');
  });
});
