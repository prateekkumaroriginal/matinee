import {clamp, formatSpeed} from '../lib/format';
import Matinee from '../native/NativeMatinee';
import {usePlayer, useProgress} from '../stores/playback';
import {useSettings} from '../stores/settings';
import type {Drag, GestureHandler, Zone} from './gestures';
import {flash, setPicture, setUi, usePlayerUi} from './ui';

/** A swipe across the whole screen covers this much, or the whole video if that is shorter. */
const SEEK_SPAN_MS = 120_000;
/** Less than a full swipe is enough to go from nothing to everything. */
const LEVEL_REACH = 1.3;

/** Where the value being dragged was when the finger landed. */
let start = 0;
let volumeLimit = 1;

/** What each gesture does. gestures.ts decides which one is happening. */
export const gestureHandler: GestureHandler = {
  doubleTapEnabled: () => useSettings.getState().gestureDoubleTap,

  onStart(drag: Drag) {
    const settings = useSettings.getState();
    const player = usePlayer.getState();
    if (player.error) {
      return false;
    }
    switch (drag) {
      case 'seek': {
        const {positionMs, durationMs} = useProgress.getState();
        if (!settings.gestureSeek || durationMs <= 0) {
          return false;
        }
        start = positionMs;
        Matinee.setScrubbing(true);
        return true;
      }
      case 'brightness':
        start = settings.gestureBrightness ? Matinee.getBrightness() : 0;
        return settings.gestureBrightness;
      case 'volume':
        start = settings.gestureVolume ? Matinee.getVolume() : 0;
        volumeLimit = Matinee.getAudioEffects().hasBoost ? 2 : 1;
        return settings.gestureVolume;
      case 'hold': {
        if (!settings.gestureHoldSpeed || !player.isPlaying) {
          return false;
        }
        Matinee.setHoldSpeed(true);
        const speed = clamp(player.speed * 2, 2, 4);
        setUi({controls: false, hud: {kind: 'label', text: `${formatSpeed(speed)} speed`}});
        return true;
      }
      case 'zoom':
        return settings.gestureZoom;
    }
  },

  onDrag(drag: Drag, fraction: number) {
    if (drag === 'seek') {
      const {durationMs} = useProgress.getState();
      const span = Math.min(durationMs, SEEK_SPAN_MS);
      const targetMs = clamp(start + fraction * span, 0, durationMs);
      Matinee.seekTo(targetMs);
      setUi({hud: {kind: 'seek', targetMs, deltaMs: targetMs - start}});
      return;
    }
    const onLeft = drag === 'brightness';
    const limit = onLeft ? 1 : volumeLimit;
    const value = clamp(start + fraction * LEVEL_REACH, 0, limit);
    if (onLeft) {
      Matinee.setBrightness(value);
    } else {
      Matinee.setVolume(value);
    }
    setUi({
      hud: {
        kind: 'level',
        icon: onLeft ? 'brightness_medium' : value === 0 ? 'volume_off' : 'volume_up',
        percent: Math.round(value * 100),
        fraction: value / limit,
        boosted: value > 1,
        onLeft,
      },
    });
  },

  onZoom(scale: number, dx: number, dy: number) {
    const {zoom, panX, panY} = usePlayerUi.getState();
    const next = clamp(zoom * scale, 0.5, 6);
    setPicture({zoom: next, panX: panX + dx, panY: panY + dy});
    setUi({hud: {kind: 'label', text: `${Math.round(next * 100)}%`}});
  },

  onEnd(drag: Drag) {
    const {zoom, hud} = usePlayerUi.getState();
    if (drag === 'seek') {
      Matinee.setScrubbing(false);
    } else if (drag === 'hold') {
      Matinee.setHoldSpeed(false);
    } else if (drag === 'zoom' && zoom >= 0.95 && zoom <= 1.05) {
      // Close enough to normal that normal is what was meant.
      setPicture({zoom: 1, panX: 0, panY: 0});
    }
    flash(hud);
  },

  onTap() {
    setUi(s => (s.panel ? {panel: null} : {controls: !s.controls}));
  },

  onDoubleTap(zone: Zone) {
    if (zone === 'center') {
      Matinee.togglePlay();
      return;
    }
    const step = useSettings.getState().seekStepSec;
    const forward = zone === 'right';
    Matinee.seekBy(forward ? step * 1000 : -step * 1000);
    const {hud} = usePlayerUi.getState();
    const already = hud?.kind === 'skip' && hud.forward === forward ? hud.seconds : 0;
    flash({kind: 'skip', seconds: already + step, forward});
  },
};
