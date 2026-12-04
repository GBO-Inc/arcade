import { getGame, type BoardProps } from './boardRegistry';

export function BoardSlot(props: BoardProps) {
  const game = getGame(props.match.gameType);
  if (!game) {
    return (
      <p role="alert" className="py-ui-8 text-center text-ui-error">
        No board is registered for {props.match.gameType}.
      </p>
    );
  }

  const Board = game.board;
  return <Board {...props} />;
}
