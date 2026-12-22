import React, {useEffect} from 'react';
import {StyleSheet, View} from 'react-native';
import {useSafeAreaInsets} from 'react-native-safe-area-context';
import {formatTime} from '../lib/format';
import {Icon, Text} from '../ui/basics';
import {numbers, type, useColors} from '../ui/theme';
import {setUi, usePlayerUi} from './ui';

/** Echoes what the finger is doing. */
export function HudOverlay() {
  const colors = useColors();
  const insets = useSafeAreaInsets();
  const hud = usePlayerUi(s => s.hud);
  const token = usePlayerUi(s => s.hudToken);
  const belowToolbar = usePlayerUi(s => s.controls && s.panel === null);

  useEffect(() => {
    const timer = setTimeout(() => setUi({hud: null}), 700);
    return () => clearTimeout(timer);
  }, [token]);

  switch (hud?.kind) {
    case 'label':
      return (
        <View pointerEvents="none" style={[styles.host, styles.top]}>
          <View style={[styles.label, {marginTop: insets.top + (belowToolbar ? 116 : 40)}]}>
            <Text style={[type.titleMedium, styles.white]}>{hud.text}</Text>
          </View>
        </View>
      );
    case 'seek':
      return (
        <View pointerEvents="none" style={styles.host}>
          <View style={styles.seek}>
            <Text style={[numbers(34), styles.seekTime]}>{formatTime(hud.targetMs)}</Text>
            <Text style={[numbers(17), {color: colors.primary}]}>
              {(hud.deltaMs >= 0 ? '+' : '−') + formatTime(Math.abs(hud.deltaMs))}
            </Text>
          </View>
        </View>
      );
    case 'skip':
      return (
        <View pointerEvents="none" style={[styles.host, hud.forward ? styles.right : styles.left]}>
          <View style={styles.skip}>
            <Icon name={hud.forward ? 'fast_forward' : 'fast_rewind'} size={32} color="white" />
            <Text style={[numbers(17), styles.white]}>{`${hud.seconds}s`}</Text>
          </View>
        </View>
      );
    case 'level': {
      const color = hud.boosted ? colors.primary : 'white';
      // Drawn on the far side from the finger, where the hand doesn't cover it.
      return (
        <View pointerEvents="none" style={[styles.host, hud.onLeft ? styles.right : styles.left]}>
          <View style={styles.level}>
            <Text style={[numbers(17), {color}]}>{hud.percent}</Text>
            <View style={styles.levelTrack}>
              <View style={{height: `${hud.fraction * 100}%`, backgroundColor: color}} />
            </View>
            <Icon name={hud.icon} size={22} color="white" />
          </View>
        </View>
      );
    }
    default:
      return null;
  }
}

const scrim = 'rgba(0,0,0,0.62)';

const styles = StyleSheet.create({
  white: {color: 'white'},
  host: {...StyleSheet.absoluteFill, alignItems: 'center', justifyContent: 'center'},
  top: {justifyContent: 'flex-start'},
  left: {alignItems: 'flex-start', paddingLeft: 60},
  right: {alignItems: 'flex-end', paddingRight: 60},
  label: {borderRadius: 24, backgroundColor: scrim, paddingHorizontal: 18, paddingVertical: 8},
  seek: {
    alignItems: 'center',
    borderRadius: 16,
    backgroundColor: scrim,
    paddingHorizontal: 24,
    paddingVertical: 12,
  },
  seekTime: {color: 'white', lineHeight: 42},
  skip: {
    width: 104,
    height: 104,
    borderRadius: 52,
    backgroundColor: scrim,
    alignItems: 'center',
    justifyContent: 'center',
  },
  level: {width: 56, alignItems: 'center', borderRadius: 16, backgroundColor: scrim, paddingVertical: 14},
  levelTrack: {
    width: 6,
    height: 116,
    marginVertical: 10,
    borderRadius: 3,
    overflow: 'hidden',
    justifyContent: 'flex-end',
    backgroundColor: 'rgba(255,255,255,0.25)',
  },
});
