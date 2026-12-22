import {create} from 'zustand';
import {accents, type Accent} from '../lib/colors';
import Matinee from '../native/NativeMatinee';

export const sortLabels = {
  Name: 'Name',
  Date: 'Date added',
  Length: 'Length',
  Size: 'Size',
};
export const themeLabels = {
  System: 'Match system',
  Dark: 'Dark',
  Light: 'Light',
};
export const orientationLabels = {
  MatchVideo: 'Match the video',
  AutoRotate: 'Follow the phone',
  Landscape: 'Always landscape',
};
export const loopLabels = {Off: 'Off', One: 'This video', All: 'Whole list'};

export type SortBy = keyof typeof sortLabels;
export type ThemeMode = keyof typeof themeLabels;
export type Orientation = keyof typeof orientationLabels;
export type LoopMode = keyof typeof loopLabels;

/** Stored by the engine; the defaults are in data/Settings.kt under the same names. */
export type Settings = {
  theme: ThemeMode;
  accent: Accent;
  grid: boolean;
  sortBy: SortBy;
  sortDescending: boolean;
  /** One address per line, newest first. */
  recentUrls: string;

  resume: boolean;
  autoNext: boolean;
  background: boolean;
  pipOnHome: boolean;
  orientation: Orientation;
  softwareDecoder: boolean;
  loop: LoopMode;
  shuffle: boolean;
  rememberSpeed: boolean;

  gestureSeek: boolean;
  gestureBrightness: boolean;
  gestureVolume: boolean;
  gestureZoom: boolean;
  gestureDoubleTap: boolean;
  gestureHoldSpeed: boolean;
  seekStepSec: number;

  subSize: number;
  /** An Android colour: a signed 32-bit ARGB number. */
  subColor: number;
  subBackground: number;
  subBold: boolean;
  subBottom: number;

  eqEnabled: boolean;
  eqPreset: number;
  /** Band levels in hundredths of a decibel, separated by commas. */
  eqBands: string;
  bassBoost: number;
};

/** A name saved by a newer version of the app may be missing here; fall back to the first option. */
function known<T extends string>(options: Record<T, unknown>, value: string): T {
  return (value in options ? value : Object.keys(options)[0]) as T;
}

function load(raw: Settings): Settings {
  return {
    ...raw,
    theme: known(themeLabels, raw.theme),
    accent: known(accents, raw.accent),
    sortBy: known(sortLabels, raw.sortBy),
    orientation: known(orientationLabels, raw.orientation),
    loop: known(loopLabels, raw.loop),
  };
}

export const useSettings = create<Settings>(() => load(Matinee.getSettings() as Settings));

Matinee.onSettings(raw => useSettings.setState(load(raw as Settings)));

export function changeSettings(patch: Partial<Settings>) {
  useSettings.setState(patch);
  Matinee.updateSettings(patch);
}
