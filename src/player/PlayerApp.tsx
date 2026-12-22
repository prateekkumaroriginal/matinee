import React, {useEffect, useRef, useState} from 'react';
import {ActivityIndicator, Animated, StyleSheet, View, type GestureResponderEvent} from 'react-native';
import {SafeAreaProvider} from 'react-native-safe-area-context';
import Matinee from '../native/NativeMatinee';
import {noticeArrival, useCurrentItem, usePlayer} from '../stores/playback';
import {useSettings} from '../stores/settings';
import {Button, Text} from '../ui/basics';
import {Themed, type, useColors} from '../ui/theme';
import {Controls} from './Controls';
import {PlayerGestures} from './gestures';
import {gestureHandler} from './gestureHandler';
import {HudOverlay} from './Hud';
import {describeError, describeNotice} from './notices';
import {BOTTOM_PANEL_FRACTION, PanelHost, SIDE_PANEL_WIDTH} from './Panels';
import {openPanel, resetUi, setPicture, setUi, usePlayerUi} from './ui';

const CONTROLS_STAY_MS = 3500;
const UNLOCK_STAYS_MS = 2500;
const NOTICE_STAYS_MS = 4500;
/** How far the bottom controls reach up the screen. */
const CONTROLS_HEIGHT = 146;

/** Everything over the picture. The picture itself is drawn by VideoLayer.kt, behind this. */
export function PlayerApp() {
  const [size, setSize] = useState({width: 0, height: 0});
  return (
    <SafeAreaProvider>
      <Themed dark>
        <View style={styles.fill} onLayout={e => setSize(e.nativeEvent.layout)}>
          {size.width > 0 && <Player width={size.width} height={size.height} />}
        </View>
      </Themed>
    </SafeAreaProvider>
  );
}

function goBack() {
  const {locked, panel} = usePlayerUi.getState();
  if (locked) {
    setUi({unlockVisible: true});
  } else if (panel) {
    openPanel(null);
  } else {
    Matinee.closePlayer();
  }
}

function Player({width, height}: {width: number; height: number}) {
  const locked = usePlayerUi(s => s.locked);
  const controls = usePlayerUi(s => s.controls);
  const panel = usePlayerUi(s => s.panel);
  const uri = useCurrentItem()?.uri;

  useEffect(resetUi, []);
  useEffect(() => {
    const subscription = Matinee.onPlayerBack(goBack);
    return () => subscription.remove();
  }, []);
  useEffect(() => setPicture({zoom: 1, panX: 0, panY: 0}), [uri]);
  useAutoHide();

  // Captions stay clear of whatever covers the picture.
  const beside = width > height;
  useEffect(() => {
    let covered = 0;
    if (panel) {
      covered = beside ? 0 : BOTTOM_PANEL_FRACTION + 0.02;
    } else if (controls && !locked) {
      covered = CONTROLS_HEIGHT / height;
    }
    Matinee.setCaptionArea(covered, panel && beside ? SIDE_PANEL_WIDTH : 0);
  }, [panel, beside, controls, locked, height]);

  if (locked) {
    return <LockedScreen />;
  }
  return (
    <>
      <GestureLayer width={width} height={height} />
      <Fade visible={controls && panel === null}>
        <Controls onBack={() => Matinee.closePlayer()} />
      </Fade>
      <Spinner />
      <HudOverlay />
      <NoticeBar />
      <ErrorCard />
      <AnimatedPanel width={width} height={height} />
    </>
  );
}

/** Controls leave on their own once the video is running and nobody is using them. */
function useAutoHide() {
  const isPlaying = usePlayer(s => s.isPlaying);
  const {controls, panel, scrubbing, touches} = usePlayerUi();
  useEffect(() => {
    if (!controls || panel || scrubbing || !isPlaying) {
      return;
    }
    const timer = setTimeout(() => setUi({controls: false}), CONTROLS_STAY_MS);
    return () => clearTimeout(timer);
  }, [controls, panel, scrubbing, touches, isPlaying]);
}

/** Fades its children in and out, and removes them once they can't be seen. */
function Fade({visible, children}: {visible: boolean; children: React.ReactNode}) {
  const [shown, present] = usePresence(visible);
  if (!present) {
    return null;
  }
  return (
    <Animated.View
      pointerEvents={visible ? 'box-none' : 'none'}
      style={[StyleSheet.absoluteFill, {opacity: shown}]}>
      {children}
    </Animated.View>
  );
}

function usePresence(visible: boolean): [Animated.Value, boolean] {
  const [shown] = useState(() => new Animated.Value(visible ? 1 : 0));
  const [lingering, setLingering] = useState(visible);
  useEffect(() => {
    if (visible) {
      setLingering(true);
    }
    const animation = Animated.timing(shown, {
      toValue: visible ? 1 : 0,
      duration: 200,
      useNativeDriver: true,
    });
    animation.start(({finished}) => {
      if (finished && !visible) {
        setLingering(false);
      }
    });
    return () => animation.stop();
  }, [shown, visible]);
  return [shown, visible || lingering];
}

function AnimatedPanel({width, height}: {width: number; height: number}) {
  const panel = usePlayerUi(s => s.panel);
  // Keeps the last one on display while it slides away.
  const [last, setLast] = useState(panel);
  if (panel && panel !== last) {
    setLast(panel);
  }
  const [shown, present] = usePresence(panel !== null);
  if (!present || !last) {
    return null;
  }
  return <PanelHost shown={shown} panel={last} width={width} height={height} />;
}

function GestureLayer({width, height}: {width: number; height: number}) {
  const [gestures] = useState(() => new PlayerGestures(gestureHandler));
  /** Fingers that landed here, as opposed to on a button. */
  const mine = useRef(new Set<string | number>());

  useEffect(() => gestures.resize(width, height), [gestures, width, height]);
  useEffect(() => () => gestures.cancel(), [gestures]);

  const touchesOf = ({nativeEvent}: GestureResponderEvent) =>
    nativeEvent.touches
      .filter(t => mine.current.has(t.identifier))
      .map(t => ({id: t.identifier, x: t.pageX, y: t.pageY}));

  return (
    <View
      collapsable={false}
      accessible
      accessibilityRole="button"
      accessibilityLabel="Show or hide controls"
      onAccessibilityTap={() => gestureHandler.onTap()}
      style={StyleSheet.absoluteFill}
      onTouchStart={e => {
        e.nativeEvent.changedTouches.forEach(t => mine.current.add(t.identifier));
        gestures.down(touchesOf(e));
      }}
      onTouchMove={e => gestures.move(touchesOf(e))}
      onTouchEnd={e => {
        e.nativeEvent.changedTouches.forEach(t => mine.current.delete(t.identifier));
        gestures.up(touchesOf(e));
      }}
      onTouchCancel={() => {
        mine.current.clear();
        gestures.cancel();
      }}
    />
  );
}

function LockedScreen() {
  const visible = usePlayerUi(s => s.unlockVisible);
  useEffect(() => {
    if (!visible) {
      return;
    }
    const timer = setTimeout(() => setUi({unlockVisible: false}), UNLOCK_STAYS_MS);
    return () => clearTimeout(timer);
  }, [visible]);
  return (
    <>
      <View
        collapsable={false}
        accessible
        accessibilityRole="button"
        accessibilityLabel="Screen locked. Show the unlock button"
        onAccessibilityTap={() => setUi({unlockVisible: true})}
        style={StyleSheet.absoluteFill}
        onTouchEnd={() => setUi(s => ({unlockVisible: !s.unlockVisible}))}
      />
      <Fade visible={visible}>
        <View pointerEvents="box-none" style={styles.unlock}>
          <Button
            icon="lock_open"
            label="Unlock"
            onPress={() => setUi({locked: false, unlockVisible: false, controls: true})}
          />
        </View>
      </Fade>
    </>
  );
}

function Spinner() {
  const waiting = usePlayer(s => s.buffering && !s.error);
  const busy = usePlayerUi(s => s.hud !== null);
  if (!waiting || busy) {
    return null;
  }
  return (
    <View pointerEvents="none" style={styles.centre}>
      <ActivityIndicator size={48} color="white" />
    </View>
  );
}

function NoticeBar() {
  const colors = useColors();
  const notice = usePlayer(s => s.notice);
  const [dismissed, setDismissed] = useState(0);
  const id = notice?.id;
  useEffect(() => {
    if (id === undefined) {
      return;
    }
    const left = noticeArrival.at + NOTICE_STAYS_MS - Date.now();
    const timer = setTimeout(() => setDismissed(id), left);
    return () => clearTimeout(timer);
  }, [id]);

  const stale = Date.now() - noticeArrival.at >= NOTICE_STAYS_MS;
  const message = notice && notice.id !== dismissed && !stale ? describeNotice(notice) : null;
  if (!notice || !message) {
    return null;
  }
  const {text, action} = message;
  return (
    <View pointerEvents="box-none" style={styles.noticeHost}>
      <View
        accessibilityLiveRegion="polite"
        style={[
          styles.notice,
          {backgroundColor: colors.containerHighest},
          action !== undefined && styles.noticeWithAction,
        ]}>
        <Text style={[type.bodyMedium, styles.noticeText]}>{text}</Text>
        {action && (
          <Button
            kind="text"
            label={action.label}
            onPress={() => {
              action.run();
              setDismissed(notice.id);
            }}
          />
        )}
      </View>
    </View>
  );
}

function ErrorCard() {
  const colors = useColors();
  const error = usePlayer(s => s.error);
  const hasNext = usePlayer(s => s.hasNext);
  const software = useSettings(s => s.softwareDecoder);
  if (!error) {
    return null;
  }
  const {title, body, decoder} = describeError(error, software);
  return (
    <View pointerEvents="box-none" style={styles.centre}>
      <View style={[styles.error, {backgroundColor: colors.containerHigh}]}>
        <Text style={[type.titleLarge, styles.centredText]}>{title}</Text>
        <Text style={[styles.errorBody, {color: colors.onSurfaceVariant}]}>{body}</Text>
        <View style={styles.errorActions}>
          {decoder ? (
            <Button
              label={software ? 'Use hardware' : 'Use software'}
              onPress={() => Matinee.setSoftwareDecoder(!software)}
            />
          ) : (
            <Button label="Try again" onPress={() => Matinee.retry()} />
          )}
          {hasNext && <Button kind="outlined" label="Skip video" onPress={() => Matinee.next()} />}
        </View>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  fill: {flex: 1},
  centre: {...StyleSheet.absoluteFill, alignItems: 'center', justifyContent: 'center', padding: 24},
  centredText: {textAlign: 'center'},
  unlock: {flex: 1, alignItems: 'flex-start', justifyContent: 'center', paddingLeft: 40},
  noticeHost: {position: 'absolute', left: 24, right: 24, bottom: 128, alignItems: 'center'},
  notice: {flexDirection: 'row', alignItems: 'center', borderRadius: 12, paddingHorizontal: 18},
  noticeWithAction: {paddingRight: 4},
  noticeText: {flexShrink: 1, paddingVertical: 14},
  error: {maxWidth: 400, borderRadius: 20, padding: 24, alignItems: 'center'},
  errorBody: {textAlign: 'center', marginTop: 6, marginBottom: 18},
  errorActions: {flexDirection: 'row', gap: 12},
});
