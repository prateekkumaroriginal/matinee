import {create} from 'zustand';
import Matinee, {type PlayerState, type PlayItem, type Progress} from '../native/NativeMatinee';

/** A live copy of the engine's state. Change it by calling the engine, not by setting it here. */
export const usePlayer = create<PlayerState>(() => Matinee.getPlayerState());
export const useQueue = create<{items: PlayItem[]}>(() => ({
  items: Matinee.getQueue(),
}));
/** Kept apart from the rest because it changes several times a second. */
export const useProgress = create<Progress>(() => Matinee.getProgress());

/** When the current notice arrived. It goes stale even while no player screen is open to show it. */
export const noticeArrival = {id: usePlayer.getState().notice?.id, at: Date.now()};

Matinee.onPlayerState(state => {
  if (state.notice?.id !== noticeArrival.id) {
    noticeArrival.id = state.notice?.id;
    noticeArrival.at = Date.now();
  }
  // Replacing rather than merging: "error" and "notice" are absent when there is none.
  usePlayer.setState(state, true);
});
Matinee.onQueue(items => useQueue.setState({items}));
Matinee.onProgress(progress => useProgress.setState(progress));

export const useCurrentItem = (): PlayItem | undefined => {
  const index = usePlayer(s => s.index);
  return useQueue(s => s.items[index]);
};
