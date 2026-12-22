import {create} from 'zustand';
import {clamp} from '../lib/format';
import Matinee, {type HistoryEntry} from '../native/NativeMatinee';

/** What has been watched and where it stopped, keyed by video address. The engine writes it. */
export const useHistory = create<Record<string, HistoryEntry | undefined>>(() =>
  Object.fromEntries(Matinee.getHistory().map(entry => [entry.uri, entry])),
);

Matinee.onHistory(entry => useHistory.setState({[entry.uri]: entry}));

export function forget(uri: string) {
  useHistory.setState(({[uri]: _, ...rest}) => rest, true);
  Matinee.removeHistory(uri);
}

export function clearHistory() {
  useHistory.setState({}, true);
  Matinee.clearHistory();
}

export function recentEntries(history: Record<string, HistoryEntry | undefined>): HistoryEntry[] {
  return Object.values(history)
    .filter((e): e is HistoryEntry => e !== undefined && e.playedAt > 0)
    .sort((a, b) => b.playedAt - a.playedAt);
}

/** 0 to 1. */
export function watchedFraction(entry?: HistoryEntry): number {
  if (!entry) {
    return 0;
  }
  if (entry.finished) {
    return 1;
  }
  return entry.durationMs > 0 ? clamp(entry.positionMs / entry.durationMs, 0, 1) : 0;
}
