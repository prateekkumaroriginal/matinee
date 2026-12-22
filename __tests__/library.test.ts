import type {Video} from '../src/native/NativeMatinee';
import {foldersOf, searchVideos, sortVideos} from '../src/stores/library';

jest.mock('../src/native/NativeMatinee', () => ({
  __esModule: true,
  default: {onLibraryChanged: jest.fn(), queryVideos: jest.fn()},
}));

const video = (name: string, folder: string, values: Partial<Video> = {}): Video => ({
  uri: `content://${folder}/${name}`,
  name,
  durationMs: 0,
  sizeBytes: 10,
  width: 0,
  height: 0,
  addedAtSec: 0,
  folderId: folder,
  folderName: folder,
  path: `/${folder}/${name}`,
  mimeType: 'video/mp4',
  ...values,
});

const videos = [
  video('Beach 10.mp4', 'Trips', {sizeBytes: 5}),
  video('Beach 2.mp4', 'Trips', {sizeBytes: 50}),
  video('On the beach.mkv', 'Series'),
];
const names = (list: Video[]) => list.map(v => v.name);

test('sorting', () => {
  expect(names(sortVideos(videos, 'Name', false))).toEqual([
    'Beach 2.mp4',
    'Beach 10.mp4',
    'On the beach.mkv',
  ]);
  expect(names(sortVideos(videos, 'Size', true))[0]).toBe('Beach 2.mp4');
});

test('folders keep the order of their videos', () => {
  const folders = foldersOf(sortVideos(videos, 'Name', false));
  expect(folders.map(f => [f.name, f.videos.length, f.sizeBytes])).toEqual([
    ['Series', 1, 10],
    ['Trips', 2, 55],
  ]);
  expect(names(folders[1].videos)).toEqual(['Beach 2.mp4', 'Beach 10.mp4']);
});

test('a search only covers the list it is given', () => {
  const trips = foldersOf(videos).find(f => f.name === 'Trips')!;
  expect(searchVideos(videos, 'BEACH')).toHaveLength(3);
  expect(names(searchVideos(trips.videos, ' beach '))).toEqual(['Beach 10.mp4', 'Beach 2.mp4']);
  expect(searchVideos(trips.videos, 'On the')).toHaveLength(0);
});
