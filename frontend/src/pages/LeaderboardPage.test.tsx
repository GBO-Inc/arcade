import { render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { ACCESS_TOKEN_KEY } from '../api/client';
import { AuthProvider } from '../hooks/AuthContext';
import { LeaderboardPage } from './LeaderboardPage';

const ME = { id: 8, username: 'bob', displayName: 'Bob' };

function entry(rank: number, userId: number, displayName: string, wins = 1) {
  return {
    rank,
    userId,
    displayName,
    wins,
    losses: 2,
    draws: 3,
    gamesPlayed: wins + 5,
  };
}

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

function mockApi(leaderboard: Response) {
  const fetchMock = vi.fn().mockImplementation((input: RequestInfo | URL) => {
    if (String(input).endsWith('/api/me')) {
      return Promise.resolve(jsonResponse(ME));
    }
    return Promise.resolve(leaderboard);
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

function renderPage() {
  localStorage.setItem(ACCESS_TOKEN_KEY, 'valid-token');
  return render(
    <MemoryRouter>
      <AuthProvider>
        <LeaderboardPage />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('LeaderboardPage', () => {
  it('shows a loading message, then the ranked rows', async () => {
    const fetchMock = mockApi(
      jsonResponse({
        game: 'TIC_TAC_TOE',
        entries: [entry(1, 7, 'Alice', 4), entry(2, 8, 'Bob')],
        me: entry(2, 8, 'Bob'),
      }),
    );
    renderPage();

    expect(screen.getByText(/loading leaderboard/i)).toBeInTheDocument();
    const alice = (await screen.findByText('Alice')).closest('tr');
    expect(alice).not.toBeNull();
    expect(
      within(alice as HTMLElement)
        .getAllByRole('cell')
        .map((cell) => cell.textContent),
    ).toEqual(['1', 'Alice', '4', '2', '3', '9']);
    expect(
      fetchMock.mock.calls.some((call) =>
        String(call[0]).endsWith('/api/leaderboard?game=TIC_TAC_TOE&limit=20'),
      ),
    ).toBe(true);
  });

  it('highlights only the viewer row', async () => {
    mockApi(
      jsonResponse({
        game: 'TIC_TAC_TOE',
        entries: [entry(1, 7, 'Alice', 4), entry(2, 8, 'Bob')],
        me: entry(2, 8, 'Bob'),
      }),
    );
    renderPage();

    const bob = (await screen.findByText('Bob')).closest('tr');
    expect(bob).toHaveAttribute('aria-current', 'true');
    expect(screen.getByText('Alice').closest('tr')).not.toHaveAttribute(
      'aria-current',
    );
  });

  it('adds the viewer row below the list when they are not in the top entries', async () => {
    mockApi(
      jsonResponse({
        game: 'TIC_TAC_TOE',
        entries: [entry(1, 7, 'Alice', 4)],
        me: entry(30, 8, 'Bob'),
      }),
    );
    renderPage();

    const bob = (await screen.findByText('Bob')).closest('tr');
    expect(bob).toHaveAttribute('aria-current', 'true');
    expect(within(bob as HTMLElement).getByText('30')).toBeInTheDocument();
  });

  it('shows an empty state when nobody has played', async () => {
    mockApi(jsonResponse({ game: 'TIC_TAC_TOE', entries: [], me: null }));
    renderPage();

    expect(
      await screen.findByText(/no games have been played yet/i),
    ).toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('shows the server message when loading fails', async () => {
    mockApi(jsonResponse({ message: 'Leaderboard unavailable' }, 500));
    renderPage();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Leaderboard unavailable',
    );
  });
});
