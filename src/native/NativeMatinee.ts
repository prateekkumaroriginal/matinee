import type {CodegenTypes, TurboModule} from 'react-native';
import {TurboModuleRegistry} from 'react-native';

/**
 * The boundary between the TypeScript app and the Android video engine.
 * The build reads this file and generates the matching Kotlin class.
 */

export type PlayItem = {
  uri: string;
  title: string;
  path?: string;
};

export type Video = {
  uri: string;
  name: string;
  durationMs: number;
  sizeBytes: number;
  width: number;
  height: number;
  addedAtSec: number;
  folderId: string;
  folderName: string;
  path: string;
  mimeType: string;
};

export type HistoryEntry = {
  uri: string;
  title: string;
  positionMs: number;
  durationMs: number;
  playedAt: number;
  finished: boolean;
};

export type Track = {
  /** Position in the engine's track list; pass it to selectTrack. */
  index: number;
  /** "video", "audio" or "text". */
  type: string;
  mime?: string;
  language?: string;
  label?: string;
  selected: boolean;
  supported: boolean;
  channels: number;
  sampleRate: number;
  width: number;
  height: number;
  frameRate: number;
  bitrate: number;
};

export type Notice = {
  /** Different for every notice, so the same message can be shown twice. */
  id: number;
  type: string;
  startMs: number;
  endMs: number;
  text: string;
};

export type PlayerError = {
  code: number;
  name: string;
};

export type PlayerState = {
  index: number;
  isPlaying: boolean;
  playWhenReady: boolean;
  buffering: boolean;
  ended: boolean;
  hasNext: boolean;
  speed: number;
  muted: boolean;
  subtitleDelayMs: number;
  /** -1 when not set. */
  loopStartMs: number;
  loopEndMs: number;
  /** Wall-clock time to pause at, or 0. */
  sleepAt: number;
  sleepAtEnd: boolean;
  tracks: Array<Track>;
  error?: PlayerError;
  notice?: Notice;
};

export type Progress = {
  positionMs: number;
  bufferedMs: number;
  durationMs: number;
};

export type AudioEffects = {
  hasEqualizer: boolean;
  hasBass: boolean;
  hasBoost: boolean;
  /** Centre frequency of each band. */
  bands: Array<number>;
  /** Band limits, in hundredths of a decibel. */
  min: number;
  max: number;
  presets: Array<string>;
};

export interface Spec extends TurboModule {
  // Settings: the engine owns the file, because playback needs it when no screen is open.
  getSettings(): CodegenTypes.UnsafeObject;
  updateSettings(patch: CodegenTypes.UnsafeObject): void;
  setBarStyle(dark: boolean): void;

  // Library
  queryVideos(): Promise<Array<Video>>;
  getThumbnail(uri: string, version: string): Promise<string>;
  renameVideo(uri: string, name: string): Promise<string>;
  deleteVideo(uri: string): Promise<boolean>;
  shareVideo(uri: string, mimeType: string): void;

  // Watch history
  getHistory(): Array<HistoryEntry>;
  removeHistory(uri: string): void;
  clearHistory(): void;

  // Opening and closing
  openPlayer(items: Array<PlayItem>, index: number): void;
  reopenPlayer(): void;
  closePlayer(): void;
  playSoundOnly(item: PlayItem): void;
  shutdown(): void;

  // Transport
  getPlayerState(): PlayerState;
  getProgress(): Progress;
  getQueue(): Array<PlayItem>;
  togglePlay(): void;
  retry(): void;
  seekTo(ms: number): void;
  seekBy(ms: number): void;
  setScrubbing(active: boolean): void;
  next(): void;
  previous(): void;
  jumpTo(index: number): void;
  setSpeed(speed: number): void;
  setHoldSpeed(active: boolean): void;
  toggleMute(): void;
  cycleSectionLoop(): void;
  sleepIn(minutes: number): void;
  sleepAtEndOfVideo(): void;
  cancelSleep(): void;
  setSoftwareDecoder(software: boolean): void;

  // Tracks
  selectTrack(index: number): void;
  turnSubtitlesOff(): void;
  pickSubtitle(): void;
  setSubtitleDelay(ms: number): void;

  // Sound
  getAudioEffects(): AudioEffects;
  applyEqualizerPreset(preset: number): void;
  /** 0 to 1 is the phone's volume, 1 to 2 is amplification. */
  getVolume(): number;
  setVolume(value: number): void;

  // Screen
  canFloat(): boolean;
  getBrightness(): number;
  setBrightness(value: number): void;
  rotate(): void;
  floatWindow(): void;
  setPicture(fit: string, zoom: number, panX: number, panY: number): void;
  setCaptionArea(bottomFraction: number, rightInset: number): void;

  readonly onSettings: CodegenTypes.EventEmitter<CodegenTypes.UnsafeObject>;
  readonly onLibraryChanged: CodegenTypes.EventEmitter<void>;
  readonly onHistory: CodegenTypes.EventEmitter<HistoryEntry>;
  readonly onPlayerState: CodegenTypes.EventEmitter<PlayerState>;
  readonly onProgress: CodegenTypes.EventEmitter<Progress>;
  readonly onQueue: CodegenTypes.EventEmitter<Array<PlayItem>>;
  readonly onPlayerBack: CodegenTypes.EventEmitter<void>;
}

export default TurboModuleRegistry.getEnforcing<Spec>('Matinee');
