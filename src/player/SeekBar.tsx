import React, {useRef, useState} from 'react';
import {StyleSheet, View, type GestureResponderEvent} from 'react-native';
import {clamp, formatTime} from '../lib/format';
import Matinee from '../native/NativeMatinee';
import {usePlayer, useProgress} from '../stores/playback';
import {useColors} from '../ui/theme';
import {setUi} from './ui';

/** The picture follows the finger while it moves along the bar. */
export function SeekBar() {
  const colors = useColors();
  const {positionMs, bufferedMs, durationMs} = useProgress();
  const loopStart = usePlayer(s => s.loopStartMs);
  const loopEnd = usePlayer(s => s.loopEndMs);
  const [width, setWidth] = useState(0);
  /** Where the finger is, from 0 to 1. The engine's own position lags behind it. */
  const [drag, setDrag] = useState<number | null>(null);
  const left = useRef(0);

  const fractionOf = (ms: number) => (durationMs > 0 ? clamp(ms / durationMs, 0, 1) : 0);
  const played = drag ?? fractionOf(positionMs);
  const shownMs = played * durationMs;

  const moveTo = ({nativeEvent}: GestureResponderEvent) => {
    const fraction = clamp((nativeEvent.pageX - left.current) / Math.max(width, 1), 0, 1);
    setDrag(fraction);
    Matinee.seekTo(fraction * durationMs);
  };
  const finish = () => {
    Matinee.setScrubbing(false);
    setUi({scrubbing: false});
    setDrag(null);
  };

  return (
    <View
      style={styles.bar}
      onLayout={e => setWidth(e.nativeEvent.layout.width)}
      accessible
      accessibilityRole="adjustable"
      accessibilityLabel="Position"
      accessibilityValue={{text: `${formatTime(shownMs)} of ${formatTime(durationMs)}`}}
      accessibilityActions={[{name: 'increment'}, {name: 'decrement'}]}
      onAccessibilityAction={e => Matinee.seekBy(e.nativeEvent.actionName === 'increment' ? 10_000 : -10_000)}
      onStartShouldSetResponder={() => durationMs > 0}
      onResponderTerminationRequest={() => false}
      onResponderGrant={e => {
        left.current = e.nativeEvent.pageX - e.nativeEvent.locationX;
        setUi({scrubbing: true});
        Matinee.setScrubbing(true);
        moveTo(e);
      }}
      onResponderMove={moveTo}
      onResponderRelease={finish}
      onResponderTerminate={finish}>
      <View pointerEvents="none" style={[styles.line, styles.whole]} />
      <View
        pointerEvents="none"
        style={[styles.line, styles.buffered, {width: fractionOf(bufferedMs) * width}]}
      />
      <View
        pointerEvents="none"
        style={[styles.line, {width: played * width, backgroundColor: colors.primary}]}
      />
      {durationMs > 0 &&
        [loopStart, loopEnd]
          .filter(ms => ms >= 0)
          .map(ms => (
            <View key={ms} pointerEvents="none" style={[styles.mark, {left: fractionOf(ms) * width - 1.5}]} />
          ))}
      <View
        pointerEvents="none"
        style={[
          styles.thumb,
          {
            backgroundColor: colors.primary,
            transform: [{translateX: played * width}, {scale: drag === null ? 0.7 : 1}],
          },
        ]}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  bar: {flex: 1, height: 44, justifyContent: 'center'},
  line: {position: 'absolute', left: 0, height: 4, borderRadius: 2},
  whole: {right: 0, backgroundColor: 'rgba(255,255,255,0.25)'},
  buffered: {backgroundColor: 'rgba(255,255,255,0.3)'},
  mark: {position: 'absolute', width: 3, height: 18, borderRadius: 1.5, backgroundColor: 'white'},
  thumb: {position: 'absolute', left: -10, width: 20, height: 20, borderRadius: 10},
});
