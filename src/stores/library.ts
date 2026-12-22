import {create} from 'zustand';
import {withoutExtension} from '../lib/format';
import {naturalOrder} from '../lib/naturalOrder';
import Matinee, {type HistoryEntry, type PlayItem, type Video} from '../native/NativeMatinee';
import type {SortBy} from './settings';

export type Folder = {
  id: string;
  name: string;
  videos: Video[];
  sizeBytes: number;
};

export const useLibrary = create<{videos: Video[]; loading: boolean}>(() => ({
  videos: [],
  loading: true,
}));

export async function refreshLibrary() {
  useLibrary.setState({videos: await Matinee.queryVideos(), loading: false});
}

Matinee.onLibraryChanged(refreshLibrary);

export const titleOf = (video: Video) => withoutExtension(video.name);

export const playItem = (video: Video): PlayItem => ({
  uri: video.uri,
  title: titleOf(video),
  path: video.path,
});

export const isNew = (video: Video, history?: HistoryEntry) =>
  Date.now() / 1000 - video.addedAtSec < 7 * 86_400 && !history?.playedAt;

const orders: Record<SortBy, (a: Video, b: Video) => number> = {
  Name: (a, b) => naturalOrder(a.name, b.name),
  Date: (a, b) => a.addedAtSec - b.addedAtSec,
  Length: (a, b) => a.durationMs - b.durationMs,
  Size: (a, b) => a.sizeBytes - b.sizeBytes,
};

export function sortVideos(videos: Video[], by: SortBy, descending: boolean) {
  const order = orders[by];
  return [...videos].sort(descending ? (a, b) => order(b, a) : order);
}

/** Groups videos that are already sorted. */
export function foldersOf(sorted: Video[]): Folder[] {
  const folders = new Map<string, Folder>();
  for (const video of sorted) {
    let folder = folders.get(video.folderId);
    if (!folder) {
      folder = {id: video.folderId, name: video.folderName, videos: [], sizeBytes: 0};
      folders.set(video.folderId, folder);
    }
    folder.videos.push(video);
    folder.sizeBytes += video.sizeBytes;
  }
  return [...folders.values()].sort((a, b) => naturalOrder(a.name, b.name));
}

export function searchVideos(videos: Video[], query: string): Video[] {
  const wanted = query.trim().toLowerCase();
  return videos.filter(video => video.name.toLowerCase().includes(wanted));
}
