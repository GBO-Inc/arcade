import { act, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ACCESS_TOKEN_KEY } from '../api/client';
import type {
  GameType,
  MatchFinalResult,
  MatchMoveEvent,
  MatchState,
} from '../games/matchTypes';
import { AuthProvider } from '../hooks/AuthContext';
import { SocketProvider } from '../hooks/SocketContext';
import { FakeStompClient } from '../realtime/fakeStompClient';
import { MatchPage } from './MatchPage';

const MATCH: MatchState = {
  matchId: 'm1',
  roomId: 42,
  gameType: 'TIC_TAC_TOE',
  status: 'IN_PROGRESS',
  players: ['7', '8'],
  currentTurnPlayerId: '7',
  state: {
    board: [
      [null, null, null],
      [null, null, null],
      [null, null, null],
    ],
  },
  moveCount: 0,
};

const PROFILES: Record<string, unknown> = {
  '7': { id: 7, displayName: 'Alice', avatarColour: '#3B82F6' },
  '8': { id: 8, displayName: 'Bob', avatarColour: '#EF4444' },
};

const TOPIC = '/topic/matches/m1';

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

/** Answers the match request with `matchResponse`; `undefined` never answers. */
function mockApi(matchResponse?: Response) {
  vi.stubGlobal(
    'fetch',
    vi.fn().mockImplementation((input: RequestInfo | URL) => {
      const url = String(input);
      if (url.endsWith('/api/me')) {
        return Promise.resolve(jsonResponse({ id: 7, username: 'alice' }));
      }
      if (url.endsWith('/api/matches/m1')) {
        return matchResponse
          ? Promise.resolve(matchResponse)
          : new Promise(() => undefined);
      }
      const profile = PROFILES[url.split('/').pop() ?? ''];
      return Promise.resolve(
        profile ? jsonResponse(profile) : jsonResponse({}, 404),
      );
    }),
  );
}

function renderMatch() {
  render(
    <MemoryRouter initialEntries={['/match/m1']}>
      <AuthProvider>
        <SocketProvider createClient={FakeStompClient.create}>
          <Routes>
            <Route path="/match/:id" element={<MatchPage />} />
            <Route path="/lobby" element={<h1>Lobby page</h1>} />
          </Routes>
        </SocketProvider>
      </AuthProvider>
    </MemoryRouter>,
  );
}

/**
 * Opens the page for a loaded match and connects the socket, as the server would. Waits for both
 * player profiles, which load separately, so name assertions do not race them.
 */
async function openMatch(match: MatchState = MATCH) {
  mockApi(jsonResponse(match));
  renderMatch();
  await screen.findByTestId('turn-indicator');
  await screen.findByText('Alice');
  await screen.findByText('Bob');
  act(() => FakeStompClient.latest.connect());
}

function deliver(destination: string, payload: unknown) {
  act(() => FakeStompClient.latest.deliver(destination, payload));
}

function moveEvent(match: Partial<MatchState>): MatchMoveEvent {
  return {
    match: { ...MATCH, ...match },
    move: { row: 0, col: 0 },
    movedBy: '7',
  };
}

function finalResult(result: Partial<MatchFinalResult>): MatchFinalResult {
  return {
    matchId: 'm1',
    roomId: 42,
    gameType: 'TIC_TAC_TOE',
    players: ['7', '8'],
    outcome: 'WIN',
    winnerId: '7',
    reason: 'Game completed',
    ...result,
  };
}

describe('MatchPage', () => {
  beforeEach(() => {
    FakeStompClient.reset();
    localStorage.setItem(ACCESS_TOKEN_KEY, 'valid-token');
  });

  describe('states', () => {
    it('shows a loading state until the match has loaded', async () => {
      mockApi();
      renderMatch();

      expect(await screen.findByText('Loading match…')).toBeVisible();
      expect(screen.queryByTestId('turn-indicator')).toBeNull();
    });

    it('shows "match not found" for an unknown match', async () => {
      mockApi(jsonResponse({ message: 'Match not found' }, 404));
      renderMatch();

      expect(await screen.findByRole('alert')).toHaveTextContent(
        'Match not found',
      );
    });

    it('shows an error to a player who is not in the match', async () => {
      mockApi(
        jsonResponse({ message: 'You are not a player in this match' }, 403),
      );
      renderMatch();

      expect(await screen.findByRole('alert')).toHaveTextContent(
        'You are not a player in this match',
      );
      expect(screen.queryByTestId('turn-indicator')).toBeNull();
      expect(FakeStompClient.latest.subscriptions.has(TOPIC)).toBe(false);
    });

    it('shows an error when the match cannot be loaded', async () => {
      mockApi(jsonResponse({ message: 'Unexpected error' }, 500));
      renderMatch();

      expect(await screen.findByRole('alert')).toHaveTextContent(
        'Could not load the match: Unexpected error',
      );
    });
  });

  describe('player panels', () => {
    it('shows both players with their colour and marks the current user', async () => {
      await openMatch();

      const alice = await screen.findByRole('group', { name: 'Alice' });
      const bob = screen.getByRole('group', { name: 'Bob' });
      expect(alice).toHaveTextContent('you');
      expect(alice).toHaveTextContent('Blue');
      expect(bob).toHaveTextContent('Red');
      expect(bob).not.toHaveTextContent('you');
    });

    it('passes the last confirmed move to the board', async () => {
      await openMatch();

      deliver(TOPIC, {
        match: {
          ...MATCH,
          currentTurnPlayerId: '8',
          moveCount: 1,
          state: {
            board: [
              [null, null, 'X'],
              [null, null, null],
              [null, null, null],
            ],
          },
        },
        move: { row: 0, col: 2 },
        movedBy: '7',
      });

      expect(
        screen.getByRole('button', { name: 'row 1, column 3, X' }),
      ).toHaveAttribute('data-last-move', 'true');
    });

    it('subscribes to the match topic and renders the board slot', async () => {
      await openMatch();

      expect(FakeStompClient.latest.subscriptions.has(TOPIC)).toBe(true);
      expect(
        screen.getByRole('grid', { name: 'Tic-tac-toe board' }),
      ).toBeVisible();
    });

    it('shows a clear error for a match with an unregistered game ID', async () => {
      // Simulates a server that already knows a game this client does not.
      await openMatch({
        ...MATCH,
        gameType: 'UNREGISTERED_GAME' as GameType,
      });

      expect(screen.getByRole('alert')).toHaveTextContent(
        'No board is registered for UNREGISTERED_GAME.',
      );
    });

    it('shows disconnected status for an offline opponent without opening the result dialog', async () => {
      await openMatch({
        ...MATCH,
        connectedPlayers: ['7'],
      });

      const bob = screen.getByRole('group', { name: 'Bob' });
      expect(bob).toHaveTextContent('disconnected');
      expect(screen.queryByRole('dialog')).toBeNull();
    });
  });

  describe('turn indicator', () => {
    it('says it is my turn when the server says so', async () => {
      await openMatch();

      expect(screen.getByTestId('turn-indicator')).toHaveTextContent(
        'Your turn',
      );
    });

    it("shows the opponent's name when it is their turn", async () => {
      await openMatch({ ...MATCH, currentTurnPlayerId: '8' });

      expect(screen.getByTestId('turn-indicator')).toHaveTextContent(
        "Bob's turn",
      );
    });

    it('changes when the server confirms a move', async () => {
      await openMatch();

      deliver(TOPIC, moveEvent({ currentTurnPlayerId: '8', moveCount: 1 }));
      expect(screen.getByTestId('turn-indicator')).toHaveTextContent(
        "Bob's turn",
      );

      deliver(TOPIC, moveEvent({ currentTurnPlayerId: '7', moveCount: 2 }));
      expect(screen.getByTestId('turn-indicator')).toHaveTextContent(
        'Your turn',
      );
    });

    it('takes the state the server sends on subscribing', async () => {
      await openMatch();

      deliver(TOPIC, { ...MATCH, currentTurnPlayerId: '8', moveCount: 1 });

      expect(screen.getByTestId('turn-indicator')).toHaveTextContent(
        "Bob's turn",
      );
    });

    it('ignores a state older than the one shown', async () => {
      await openMatch();
      deliver(TOPIC, moveEvent({ currentTurnPlayerId: '8', moveCount: 3 }));

      deliver(TOPIC, { ...MATCH, currentTurnPlayerId: '7', moveCount: 2 });

      expect(screen.getByTestId('turn-indicator')).toHaveTextContent(
        "Bob's turn",
      );
    });

    it('takes only who is connected from an older state', async () => {
      await openMatch();
      deliver(
        TOPIC,
        moveEvent({
          status: 'FINISHED',
          currentTurnPlayerId: null,
          moveCount: 3,
        }),
      );

      deliver(TOPIC, {
        ...MATCH,
        connectedPlayers: ['7'],
        moveCount: 2,
      });

      expect(screen.getByRole('group', { name: 'Bob' })).toHaveTextContent(
        'disconnected',
      );
      expect(screen.getByTestId('turn-indicator')).toHaveTextContent(
        'Match over',
      );
    });
  });

  describe('result dialog', () => {
    it('is not shown while the match is running', async () => {
      await openMatch();

      expect(screen.queryByRole('dialog')).toBeNull();
    });

    it('tells the winner they won', async () => {
      await openMatch();

      deliver(TOPIC, finalResult({ winnerId: '7' }));

      expect(screen.getByRole('dialog', { name: 'You won' })).toBeVisible();
    });

    it('tells the loser they lost', async () => {
      await openMatch();

      deliver(TOPIC, finalResult({ winnerId: '8' }));

      expect(screen.getByRole('dialog', { name: 'You lost' })).toBeVisible();
    });

    it('shows a draw', async () => {
      await openMatch();

      deliver(TOPIC, finalResult({ outcome: 'DRAW', winnerId: null }));

      expect(screen.getByRole('dialog', { name: 'Draw' })).toBeVisible();
    });

    it('shows an abandoned match with the reason', async () => {
      await openMatch();

      deliver(
        TOPIC,
        finalResult({
          outcome: 'ABANDONED',
          winnerId: null,
          reason: 'All players disconnected',
        }),
      );

      const dialog = screen.getByRole('dialog', { name: 'Match abandoned' });
      expect(dialog).toHaveTextContent('All players disconnected');
    });

    it('appears after the last move event without moving the turn indicator', async () => {
      await openMatch();

      deliver(
        TOPIC,
        moveEvent({ status: 'FINISHED', currentTurnPlayerId: null }),
      );
      deliver(TOPIC, finalResult({ winnerId: '7' }));

      expect(screen.getByRole('dialog', { name: 'You won' })).toBeVisible();
      expect(screen.getByTestId('turn-indicator')).toHaveTextContent(
        'Match over',
      );
    });

    it('leads back to the lobby', async () => {
      await openMatch();
      deliver(TOPIC, finalResult({ winnerId: '7' }));

      fireEvent.click(screen.getByRole('button', { name: 'Back to lobby' }));

      expect(
        await screen.findByRole('heading', { name: 'Lobby page' }),
      ).toBeVisible();
    });

    it('offers rematch and sends a request', async () => {
      await openMatch();
      deliver(TOPIC, finalResult({ winnerId: '7' }));

      fireEvent.click(screen.getByRole('button', { name: 'Rematch' }));

      expect(
        screen.getByText(/waiting for your opponent to answer/i),
      ).toBeVisible();
      expect(FakeStompClient.latest.published).toContainEqual({
        destination: '/app/match/m1/rematch/request',
        body: '{}',
      });
    });

    it('shows an incoming request with accept and decline actions', async () => {
      await openMatch();
      deliver(TOPIC, finalResult({ winnerId: '7' }));
      deliver('/user/queue/rematch', {
        type: 'REMATCH_REQUESTED',
        matchId: 'm1',
        requesterId: '8',
        expiresAt: '2026-12-01T12:00:30Z',
      });

      fireEvent.click(screen.getByRole('button', { name: 'Accept' }));
      expect(FakeStompClient.latest.published).toContainEqual({
        destination: '/app/match/m1/rematch/accept',
        body: '{}',
      });

      fireEvent.click(screen.getByRole('button', { name: 'Decline' }));
      expect(FakeStompClient.latest.published).toContainEqual({
        destination: '/app/match/m1/rematch/decline',
        body: '{}',
      });
    });

    it.each([
      [
        {
          type: 'REMATCH_DECLINED',
          matchId: 'm1',
          reason: 'DECLINED',
        },
        /opponent declined the rematch/i,
      ],
      [
        {
          type: 'REMATCH_CANCELLED',
          matchId: 'm1',
          reason: 'LEFT',
        },
        /opponent left the match/i,
      ],
      [
        {
          type: 'REMATCH_TIMED_OUT',
          matchId: 'm1',
          reason: 'NO_RESPONSE',
        },
        /did not answer within 30 seconds/i,
      ],
    ])('shows rematch status for %o', async (event, message) => {
      await openMatch();
      deliver(TOPIC, finalResult({ winnerId: '7' }));
      deliver('/user/queue/rematch', event);

      expect(screen.getByRole('status')).toHaveTextContent(message);
    });

    it('redirects on REMATCH_STARTED', async () => {
      await openMatch();
      deliver(TOPIC, finalResult({ winnerId: '7' }));
      deliver('/user/queue/rematch', {
        type: 'REMATCH_STARTED',
        oldMatchId: 'm1',
        newMatchId: 'm2',
        game: 'TIC_TAC_TOE',
      });

      expect(
        await screen.findByRole('heading', { name: 'Match not found' }),
      ).toBeVisible();
    });

    it('cancels an active rematch when leaving for the lobby', async () => {
      await openMatch();
      deliver(TOPIC, finalResult({ winnerId: '7' }));
      fireEvent.click(screen.getByRole('button', { name: 'Rematch' }));
      fireEvent.click(screen.getByRole('button', { name: 'Back to lobby' }));

      expect(FakeStompClient.latest.published).toContainEqual({
        destination: '/app/match/m1/rematch/cancel',
        body: '{}',
      });
    });
  });

  describe('server errors', () => {
    it('shows an error for this match', async () => {
      await openMatch();

      deliver('/user/queue/errors', {
        code: 'NOT_YOUR_TURN',
        message: 'Not your turn',
        matchId: 'm1',
      });

      expect(screen.getByRole('alert')).toHaveTextContent('Not your turn');
    });

    it('ignores errors for other matches', async () => {
      await openMatch();

      deliver('/user/queue/errors', {
        code: 'NOT_YOUR_TURN',
        message: 'Not your turn',
        matchId: 'other',
      });

      expect(screen.queryByRole('alert')).toBeNull();
    });
  });
});
