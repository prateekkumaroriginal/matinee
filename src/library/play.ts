import type {HistoryEntry, Video} from '../native/NativeMatinee';
import Matinee from '../native/NativeMatinee';
import {playItem, sortVideos, useLibrary} from '../stores/library';
import {useSettings} from '../stores/settings';

export function playVideo(videos: Video[], video: Video) {
  Matinee.openPlayer(videos.map(playItem), Math.max(videos.indexOf(video), 0));
}

export function playEntry(entry: HistoryEntry) {
  const {videos} = useLibrary.getState();
  const video = videos.find(v => v.uri === entry.uri);
  if (!video) {
    Matinee.openPlayer([{uri: entry.uri, title: entry.title}], 0);
    return;
  }
  // Bring the rest of the folder along so next and previous work.
  const {sortBy, sortDescending} = useSettings.getState();
  const folder = videos.filter(v => v.folderId === video.folderId);
  playVideo(sortVideos(folder, sortBy, sortDescending), video);
}

export function playLink(url: string) {
  const path = url.replace(/[?#].*$/, '').replace(/^\w+:\/\//, '');
  const last = path.split('/').filter(Boolean).pop() ?? url;
  let title = last;
  try {
    title = decodeURIComponent(last);
  } catch {
    // A stray percent sign: show the address as it was typed.
  }
  Matinee.openPlayer([{uri: url, title}], 0);
}
