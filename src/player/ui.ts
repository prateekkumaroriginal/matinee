import {create} from 'zustand';
import Matinee from '../native/NativeMatinee';
import type {IconName} from '../ui/glyphs';

export const fitLabels = {
  Fit: 'Fit to screen',
  Crop: 'Crop to fill',
  Stretch: 'Stretch',
  Original: '100%',
  Wide: '16:9',
  Classic: '4:3',
};
export type Fit = keyof typeof fitLabels;
export const fits = Object.keys(fitLabels) as Fit[];

export type Panel = 'audio' | 'subtitles' | 'speed' | 'sleep' | 'equalizer' | 'queue' | 'info' | 'more';

/** What the finger is doing right now, echoed on screen. */
export type Hud =
  | {kind: 'level'; icon: IconName; percent: number; fraction: number; boosted: boolean; onLeft: boolean}
  | {kind: 'seek'; targetMs: number; deltaMs: number}
  | {kind: 'skip'; seconds: number; forward: boolean}
  | {kind: 'label'; text: string};

type PlayerUi = {
  controls: boolean;
  locked: boolean;
  unlockVisible: boolean;
  panel: Panel | null;
  hud: Hud | null;
  /** Bumped when the hud should disappear on its own. */
  hudToken: number;
  fit: Fit;
  zoom: number;
  panX: number;
  panY: number;
  /** Bumped by every touch on a control, to restart the hide timer. */
  touches: number;
  scrubbing: boolean;
};

const fresh: PlayerUi = {
  controls: true,
  locked: false,
  unlockVisible: false,
  panel: null,
  hud: null,
  hudToken: 0,
  fit: 'Fit',
  zoom: 1,
  panX: 0,
  panY: 0,
  touches: 0,
  scrubbing: false,
};

export const usePlayerUi = create<PlayerUi>(() => fresh);
export const setUi = usePlayerUi.setState;

export const resetUi = () => {
  setUi(fresh, true);
  showPicture();
};

export const openPanel = (panel: Panel | null) => setUi({panel});

/** Runs a control's action and keeps the controls on screen a little longer. */
export function touch(action: () => void) {
  setUi(s => ({touches: s.touches + 1}));
  action();
}

/** Shows something briefly. */
export function flash(hud: Hud | null) {
  setUi(s => ({hud, hudToken: s.hudToken + 1}));
}

export const flashText = (text: string) => flash({kind: 'label', text});

export function changeFit(fit: Fit) {
  setPicture({fit, zoom: 1, panX: 0, panY: 0});
  flashText(fitLabels[fit]);
}

export function setPicture(picture: Partial<Pick<PlayerUi, 'fit' | 'zoom' | 'panX' | 'panY'>>) {
  setUi(picture);
  showPicture();
}

function showPicture() {
  const {fit, zoom, panX, panY} = usePlayerUi.getState();
  Matinee.setPicture(fit, zoom, panX, panY);
}
