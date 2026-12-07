import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import { apiClient, ACCESS_TOKEN_KEY } from './api/client';
import { AppRoutes } from './App';
import { AuthProvider } from './hooks/AuthContext';

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

const IN_PROGRESS_MATCH = {
  matchId: 'room-42',
  roomId: 42,
  gameType: 'TIC_TAC_TOE',
  status: 'IN_PROGRESS',
  players: ['7', '8'],
  currentTurnPlayerId: '7',
  state: {},
  moveCount: 0,
};

const EMPTY_HISTORY = {
  items: [],
  page: 0,
  size: 20,
  totalItems: 0,
  totalPages: 0,
};

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <AppRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('authentication', () => {
  it('restores a valid stored token on app start', async () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'valid-token');
    const fetchMock = vi
      .fn()
      .mockImplementation(() =>
        Promise.resolve(jsonResponse({ id: 7, email: 'player@example.com' })),
      );
    vi.stubGlobal('fetch', fetchMock);

    renderAt('/lobby');

    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeVisible();
    const requestOptions = fetchMock.mock.calls[0][1] as RequestInit;
    expect(new Headers(requestOptions.headers).get('Authorization')).toBe(
      'Bearer valid-token',
    );
  });

  it('clears an invalid token and redirects to login on app start', async () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'expired-token');
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse({}, 401)));

    renderAt('/profile');

    expect(await screen.findByRole('heading', { name: 'Login' })).toBeVisible();
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBeNull();
    expect(screen.queryByRole('heading', { name: 'Profile' })).toBeNull();
  });

  it('returns to the originally requested protected page after login', async () => {
    const fetchMock = vi.fn().mockImplementation((input: RequestInfo | URL) => {
      if (String(input).endsWith('/api/auth/login')) {
        return Promise.resolve(
          jsonResponse({
            accessToken: 'new-token',
            tokenType: 'Bearer',
            expiresAt: '2026-11-15T00:00:00Z',
          }),
        );
      }

      if (String(input).endsWith('/api/matches/room-42')) {
        return Promise.resolve(jsonResponse(IN_PROGRESS_MATCH));
      }

      return Promise.resolve(
        jsonResponse({ id: 7, email: 'player@example.com' }),
      );
    });
    vi.stubGlobal('fetch', fetchMock);

    renderAt('/match/room-42');

    expect(await screen.findByRole('heading', { name: 'Login' })).toBeVisible();
    fireEvent.change(screen.getByLabelText('Username'), {
      target: { value: 'player1' },
    });
    fireEvent.change(screen.getByLabelText('Password'), {
      target: { value: 'secret' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByTestId('turn-indicator')).toHaveTextContent(
      'Your turn',
    );
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBe('new-token');
    expect(fetchMock).toHaveBeenNthCalledWith(
      1,
      '/api/auth/login',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({
          username: 'player1',
          password: 'secret',
        }),
      }),
    );
  });

  it('logs out after any API call returns 401', async () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'valid-token');
    const fetchMock = vi.fn().mockImplementation((input: RequestInfo | URL) => {
      const url = String(input);
      if (url.endsWith('/api/private')) {
        return Promise.resolve(jsonResponse({ message: 'Unauthorized' }, 401));
      }
      return Promise.resolve(
        jsonResponse(
          url.includes('/api/matches/mine')
            ? EMPTY_HISTORY
            : { id: 7, email: 'player@example.com' },
        ),
      );
    });
    vi.stubGlobal('fetch', fetchMock);

    function TriggerUnauthorizedRequest() {
      return (
        <button
          onClick={() => {
            void apiClient.get('/api/private').catch(() => undefined);
          }}
        >
          Load private data
        </button>
      );
    }

    render(
      <MemoryRouter initialEntries={['/history']}>
        <AuthProvider>
          <AppRoutes />
          <TriggerUnauthorizedRequest />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(
      await screen.findByRole('heading', { name: 'History' }),
    ).toBeVisible();
    fireEvent.click(screen.getByRole('button', { name: 'Load private data' }));

    expect(await screen.findByRole('heading', { name: 'Login' })).toBeVisible();
    await waitFor(() =>
      expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBeNull(),
    );
  });

  it('shows the server message after a wrong password and still returns to the requested page', async () => {
    let loginAttempts = 0;
    const fetchMock = vi.fn().mockImplementation((input: RequestInfo | URL) => {
      if (String(input).endsWith('/api/auth/login')) {
        loginAttempts += 1;
        return Promise.resolve(
          loginAttempts === 1
            ? jsonResponse({ detail: 'Invalid username or password' }, 401)
            : jsonResponse({ accessToken: 'new-token' }),
        );
      }
      if (String(input).includes('/api/matches/mine')) {
        return Promise.resolve(jsonResponse(EMPTY_HISTORY));
      }

      return Promise.resolve(jsonResponse({ id: 7, username: 'player1' }));
    });
    vi.stubGlobal('fetch', fetchMock);

    renderAt('/history');
    expect(await screen.findByRole('heading', { name: 'Login' })).toBeVisible();

    function submitLogin(password: string) {
      fireEvent.change(screen.getByLabelText('Username'), {
        target: { value: 'player1' },
      });
      fireEvent.change(screen.getByLabelText('Password'), {
        target: { value: password },
      });
      fireEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    }

    submitLogin('wrong');
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Invalid username or password',
    );

    submitLogin('secret');
    expect(
      await screen.findByRole('heading', { name: 'History' }),
    ).toBeVisible();
  });

  it('returns to the requested page after an expired token is replaced by a new login', async () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'expired-token');
    const fetchMock = vi.fn().mockImplementation((input: RequestInfo | URL) => {
      const url = String(input);
      if (url.endsWith('/api/auth/login')) {
        return Promise.resolve(jsonResponse({ accessToken: 'new-token' }));
      }
      if (localStorage.getItem(ACCESS_TOKEN_KEY) === 'expired-token') {
        return Promise.resolve(jsonResponse({}, 401));
      }
      if (url.includes('/api/leaderboard')) {
        return Promise.resolve(
          jsonResponse({ game: 'TIC_TAC_TOE', entries: [], me: null }),
        );
      }
      return Promise.resolve(jsonResponse({ id: 7, username: 'player1' }));
    });
    vi.stubGlobal('fetch', fetchMock);

    renderAt('/leaderboard');
    expect(await screen.findByRole('heading', { name: 'Login' })).toBeVisible();

    fireEvent.change(screen.getByLabelText('Username'), {
      target: { value: 'player1' },
    });
    fireEvent.change(screen.getByLabelText('Password'), {
      target: { value: 'secret' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(
      await screen.findByRole('heading', { name: 'Leaderboard' }),
    ).toBeVisible();
  });

  it('logs out when the session cannot be checked on app start', async () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'valid-token');
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse({}, 500)));

    renderAt('/lobby');

    expect(await screen.findByRole('heading', { name: 'Login' })).toBeVisible();
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBeNull();
  });

  it('checks the session once, not on every page change', async () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'valid-token');
    const fetchMock = vi
      .fn()
      .mockImplementation((input: RequestInfo | URL) =>
        Promise.resolve(
          jsonResponse(
            String(input).endsWith('/api/rooms')
              ? []
              : String(input).includes('/api/leaderboard')
                ? { game: 'TIC_TAC_TOE', entries: [], me: null }
                : String(input).includes('/api/matches/mine')
                  ? EMPTY_HISTORY
                  : { id: 7, username: 'player1' },
          ),
        ),
      );
    vi.stubGlobal('fetch', fetchMock);

    render(
      <MemoryRouter initialEntries={['/lobby']}>
        <AuthProvider>
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>,
    );
    expect(await screen.findByRole('heading', { name: 'Lobby' })).toBeVisible();
    fireEvent.click(screen.getByRole('link', { name: 'Leaderboard' }));
    expect(
      await screen.findByRole('heading', { name: 'Leaderboard' }),
    ).toBeVisible();
    fireEvent.click(screen.getByRole('link', { name: 'History' }));
    expect(
      await screen.findByRole('heading', { name: 'History' }),
    ).toBeVisible();

    expect(
      fetchMock.mock.calls.filter(([input]) =>
        String(input).endsWith('/api/me'),
      ),
    ).toHaveLength(1);
  });
});
