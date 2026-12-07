import { act, fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { ACCESS_TOKEN_KEY } from '../api/client';
import { HistoryPage } from './HistoryPage';

function item(matchId: string, opponentName: string, outcome = 'WIN') {
  return {
    matchId,
    game: 'TIC_TAC_TOE',
    outcome,
    result: outcome === 'DRAW' ? 'DRAW' : 'WIN',
    opponentId: 2,
    opponentName,
    finishedAt: '2026-12-01T12:00:00Z',
    moveCount: 7,
  };
}

function historyPage(items: unknown[], page = 0, totalPages = 1) {
  return { items, page, size: 20, totalItems: items.length, totalPages };
}

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

/** Answers each history request with the next response in the list. */
function mockHistory(...responses: Response[]) {
  const fetchMock = vi.fn();
  responses.forEach((response) => fetchMock.mockResolvedValueOnce(response));
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

function requestedUrl(fetchMock: ReturnType<typeof vi.fn>, call: number) {
  return String(fetchMock.mock.calls[call][0]);
}

function renderPage() {
  localStorage.setItem(ACCESS_TOKEN_KEY, 'valid-token');
  return render(
    <MemoryRouter>
      <HistoryPage />
    </MemoryRouter>,
  );
}

describe('HistoryPage', () => {
  it('shows a loading message, then one row per match', async () => {
    const fetchMock = mockHistory(
      jsonResponse(
        historyPage([item('m1', 'Alice'), item('m2', 'Bob', 'LOSS')]),
      ),
    );
    renderPage();

    expect(screen.getByText(/loading matches/i)).toBeInTheDocument();
    const alice = (await screen.findByText('Alice')).closest('tr');
    expect(
      within(alice as HTMLElement)
        .getAllByRole('cell')
        .map((cell) => cell.textContent),
    ).toEqual([
      expect.stringMatching(/2026/),
      'Tic-Tac-Toe',
      'Alice',
      'Win',
      '7',
    ]);
    expect(requestedUrl(fetchMock, 0)).toMatch(
      /\/api\/matches\/mine\?page=0&size=20$/,
    );
  });

  it('shows the outcome as a text label with an outcome colour', async () => {
    mockHistory(
      jsonResponse(
        historyPage([
          item('m1', 'Alice', 'WIN'),
          item('m2', 'Bob', 'LOSS'),
          item('m3', 'Carol', 'DRAW'),
          item('m4', 'Dave', 'ABANDONED'),
        ]),
      ),
    );
    renderPage();

    const win = await screen.findByText('Win');
    const loss = screen.getByText('Loss');
    const draw = screen.getByText('Draw');
    const abandoned = screen.getByText('Abandoned');
    expect(win.className).toMatch(/success/);
    expect(loss.className).toMatch(/error/);
    expect(draw.className).toMatch(/info/);
    expect(abandoned.className).toMatch(/muted/);
  });

  it('ignores an older filter or page response after a newer request resolves', async () => {
    let resolveAll!: (response: Response) => void;
    let resolveTic!: (response: Response) => void;
    const fetchMock = vi.fn().mockImplementation((input: RequestInfo | URL) => {
      const url = String(input);
      return new Promise<Response>((resolve) => {
        if (url.includes('game=TIC_TAC_TOE')) {
          resolveTic = resolve;
        } else {
          resolveAll = resolve;
        }
      });
    });
    vi.stubGlobal('fetch', fetchMock);
    renderPage();

    fireEvent.change(screen.getByLabelText('Game'), {
      target: { value: 'TIC_TAC_TOE' },
    });

    await vi.waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    await act(async () => {
      resolveTic(jsonResponse(historyPage([item('m2', 'Bob')])));
    });
    expect(await screen.findByText('Bob')).toBeInTheDocument();

    await act(async () => {
      resolveAll(jsonResponse(historyPage([item('m1', 'Alice')])));
    });
    expect(screen.getByText('Bob')).toBeInTheDocument();
    expect(screen.queryByText('Alice')).not.toBeInTheDocument();
  });

  it('falls back for unknown games and missing opponent names', async () => {
    mockHistory(
      jsonResponse(
        historyPage([
          {
            ...item('m1', ''),
            game: 'NEW_GAME',
            opponentName: null,
          },
        ]),
      ),
    );
    renderPage();

    expect(await screen.findByText('NEW_GAME')).toBeInTheDocument();
    expect(screen.getByText('Unknown player')).toBeInTheDocument();
  });

  it('filters by game', async () => {
    const fetchMock = mockHistory(
      jsonResponse(historyPage([item('m1', 'Alice')])),
      jsonResponse(historyPage([item('m1', 'Alice')])),
    );
    renderPage();
    await screen.findByText('Alice');

    fireEvent.change(screen.getByLabelText('Game'), {
      target: { value: 'TIC_TAC_TOE' },
    });

    await vi.waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    expect(requestedUrl(fetchMock, 1)).toMatch(
      /page=0&size=20&game=TIC_TAC_TOE$/,
    );
  });

  it('pages forward and back', async () => {
    const fetchMock = mockHistory(
      jsonResponse(historyPage([item('m1', 'Alice')], 0, 2)),
      jsonResponse(historyPage([item('m2', 'Bob')], 1, 2)),
      jsonResponse(historyPage([item('m1', 'Alice')], 0, 2)),
    );
    renderPage();
    await screen.findByText('Alice');
    expect(screen.getByText('Page 1 of 2')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /previous/i })).toBeDisabled();

    fireEvent.click(screen.getByRole('button', { name: /next/i }));

    expect(await screen.findByText('Bob')).toBeInTheDocument();
    expect(screen.getByText('Page 2 of 2')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /next/i })).toBeDisabled();
    expect(requestedUrl(fetchMock, 1)).toMatch(/page=1&size=20$/);

    fireEvent.click(screen.getByRole('button', { name: /previous/i }));
    expect(await screen.findByText('Alice')).toBeInTheDocument();
  });

  it('shows an empty state when there are no matches', async () => {
    mockHistory(jsonResponse(historyPage([], 0, 0)));
    renderPage();

    expect(
      await screen.findByText(/you have not finished any matches yet/i),
    ).toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('shows the server message when loading fails', async () => {
    mockHistory(jsonResponse({ message: 'History unavailable' }, 500));
    renderPage();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'History unavailable',
    );
  });
});
