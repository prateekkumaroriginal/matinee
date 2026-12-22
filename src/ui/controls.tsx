import React, {useEffect, useRef, useState} from 'react';
import {Animated, StyleSheet, View, type GestureResponderEvent} from 'react-native';
import {clamp} from '../lib/format';
import {useColors} from './theme';

/** Drawn only; the row around it handles the tap. */
export function Switch({value}: {value: boolean}) {
  const colors = useColors();
  const [at] = useState(() => new Animated.Value(value ? 1 : 0));
  useEffect(() => {
    Animated.timing(at, {toValue: value ? 1 : 0, duration: 140, useNativeDriver: true}).start();
  }, [at, value]);
  return (
    <View
      style={[
        styles.switch,
        value
          ? {backgroundColor: colors.primary, borderColor: colors.primary}
          : {backgroundColor: colors.containerHighest, borderColor: colors.outline},
      ]}>
      <Animated.View
        style={[
          styles.switchThumb,
          {backgroundColor: value ? colors.onPrimary : colors.outline},
          {
            transform: [
              {translateX: at.interpolate({inputRange: [0, 1], outputRange: [0, 20]})},
              {scale: at.interpolate({inputRange: [0, 1], outputRange: [0.7, 1]})},
            ],
          },
        ]}
      />
    </View>
  );
}

/** Drawn only, like Switch. */
export function Radio({selected}: {selected: boolean}) {
  const colors = useColors();
  const color = selected ? colors.primary : colors.onSurfaceVariant;
  return (
    <View style={[styles.radio, {borderColor: color}]}>
      {selected && <View style={[styles.radioDot, {backgroundColor: color}]} />}
    </View>
  );
}

type SliderProps = {
  label: string;
  /** What a screen reader says the value is. */
  valueText: string;
  value: number;
  min: number;
  max: number;
  onChange: (value: number) => void;
};

/**
 * A sideways drag moves the slider; an up or down drag is left to the list it sits in.
 */
export function Slider({label, valueText, value, min, max, onChange}: SliderProps) {
  const colors = useColors();
  const [width, setWidth] = useState(0);
  const start = useRef<{pageX: number; pageY: number; x: number} | null>(null);
  // Follows the finger at once, without waiting for the new value to come back round.
  const [dragging, setDragging] = useState<number | null>(null);

  const inner = Math.max(width - THUMB, 1);
  const shown = dragging ?? value;
  const fraction = clamp((shown - min) / (max - min), 0, 1);

  const moveTo = (e: GestureResponderEvent) => {
    if (!start.current) {
      return;
    }
    const x = start.current.x + e.nativeEvent.pageX - start.current.pageX;
    const next = min + clamp((x - THUMB / 2) / inner, 0, 1) * (max - min);
    setDragging(next);
    onChange(next);
  };
  const finish = () => {
    start.current = null;
    setDragging(null);
  };

  return (
    <View
      style={styles.slider}
      onLayout={e => setWidth(e.nativeEvent.layout.width)}
      accessible
      accessibilityRole="adjustable"
      accessibilityLabel={label}
      accessibilityValue={{text: valueText}}
      accessibilityActions={[{name: 'increment'}, {name: 'decrement'}]}
      onAccessibilityAction={e => {
        const step = (max - min) / 20;
        const by = e.nativeEvent.actionName === 'increment' ? step : -step;
        onChange(clamp(value + by, min, max));
      }}
      onTouchStart={({nativeEvent: t}) => {
        start.current = {pageX: t.pageX, pageY: t.pageY, x: t.locationX};
      }}
      onTouchEnd={e => {
        const from = start.current;
        const {pageX, pageY} = e.nativeEvent;
        if (from && dragging === null && Math.hypot(pageX - from.pageX, pageY - from.pageY) < 8) {
          moveTo(e);
        }
        finish();
      }}
      onTouchCancel={finish}
      onMoveShouldSetResponder={({nativeEvent: t}) => {
        const from = start.current;
        const dx = from ? Math.abs(t.pageX - from.pageX) : 0;
        return from !== null && dx > 4 && dx > Math.abs(t.pageY - from.pageY);
      }}
      // True stops the surrounding list from taking the drag back.
      onResponderGrant={() => true}
      onResponderTerminationRequest={() => false}
      onResponderMove={moveTo}>
      <View pointerEvents="none" style={[styles.track, {backgroundColor: colors.primaryContainer}]} />
      <View
        pointerEvents="none"
        style={[styles.track, {backgroundColor: colors.primary, right: undefined, width: fraction * inner}]}
      />
      <View
        pointerEvents="none"
        style={[styles.thumb, {backgroundColor: colors.primary, transform: [{translateX: fraction * inner}]}]}
      />
    </View>
  );
}

const THUMB = 20;

const styles = StyleSheet.create({
  switch: {width: 52, height: 32, borderRadius: 16, borderWidth: 2, padding: 2},
  switchThumb: {width: 24, height: 24, borderRadius: 12},
  radio: {
    width: 20,
    height: 20,
    borderRadius: 10,
    borderWidth: 2,
    alignItems: 'center',
    justifyContent: 'center',
  },
  radioDot: {width: 10, height: 10, borderRadius: 5},
  slider: {height: 44, justifyContent: 'center'},
  track: {
    position: 'absolute',
    left: THUMB / 2,
    right: THUMB / 2,
    height: 4,
    borderRadius: 2,
  },
  thumb: {position: 'absolute', left: 0, width: THUMB, height: THUMB, borderRadius: THUMB / 2},
});
