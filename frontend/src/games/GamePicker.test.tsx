import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { GamePicker } from './GamePicker';

describe('GamePicker', () => {
  it('renders game names, icons, rules and player ranges', () => {
    render(<GamePicker />);

    expect(
      screen.getByRole('heading', { name: 'Available games' }),
    ).toBeVisible();
    expect(screen.getByRole('heading', { name: 'Tic-Tac-Toe' })).toBeVisible();
    expect(screen.getByText('X O')).toBeVisible();
    expect(
      screen.getByText('Place three marks in a row to win.'),
    ).toBeVisible();
    expect(screen.getByText('2 players')).toBeVisible();
  });

  it('selects a game with an accessible radio control', () => {
    const onSelect = vi.fn();
    render(<GamePicker onSelect={onSelect} />);

    const game = screen.getByRole('radio', { name: 'Tic-Tac-Toe' });
    expect(game).not.toBeChecked();
    fireEvent.click(game);

    expect(onSelect).toHaveBeenCalledWith('TIC_TAC_TOE');
  });
});
