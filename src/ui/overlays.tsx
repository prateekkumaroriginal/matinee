import React, {useEffect, useState} from 'react';
import {Animated, BackHandler, Easing, Keyboard, Pressable, ScrollView, StyleSheet, View} from 'react-native';
import {useSafeAreaInsets} from 'react-native-safe-area-context';
import {Text} from './basics';
import {type, useColors} from './theme';

/** Handles the back button while mounted. The most recently mounted one wins. */
export function useBack(onBack: () => void, enabled = true) {
  useEffect(() => {
    if (!enabled) {
      return;
    }
    const subscription = BackHandler.addEventListener('hardwareBackPress', () => {
      onBack();
      return true;
    });
    return () => subscription.remove();
  }, [onBack, enabled]);
}

function useKeyboardHeight() {
  const [height, setHeight] = useState(0);
  useEffect(() => {
    const show = Keyboard.addListener('keyboardDidShow', e => setHeight(e.endCoordinates.height));
    const hide = Keyboard.addListener('keyboardDidHide', () => setHeight(0));
    return () => {
      show.remove();
      hide.remove();
    };
  }, []);
  return height;
}

function useEntrance() {
  const [shown] = useState(() => new Animated.Value(0));
  useEffect(() => {
    Animated.timing(shown, {
      toValue: 1,
      duration: 220,
      easing: Easing.out(Easing.cubic),
      useNativeDriver: true,
    }).start();
  }, [shown]);
  return shown;
}

function Scrim({shown, onPress}: {shown: Animated.Value; onPress: () => void}) {
  return (
    <Animated.View style={[StyleSheet.absoluteFill, styles.scrim, {opacity: shown}]}>
      <Pressable accessibilityLabel="Dismiss" onPress={onPress} style={StyleSheet.absoluteFill} />
    </Animated.View>
  );
}

type OverlayProps = {onDismiss: () => void; children: React.ReactNode};

/** Slides up from the bottom. */
export function Sheet({onDismiss, children}: OverlayProps) {
  const colors = useColors();
  const insets = useSafeAreaInsets();
  const shown = useEntrance();
  useBack(onDismiss);
  return (
    <View style={[StyleSheet.absoluteFill, styles.sheetHost]} accessibilityViewIsModal>
      <Scrim shown={shown} onPress={onDismiss} />
      <Animated.View
        style={[
          styles.sheet,
          {
            backgroundColor: colors.containerLow,
            marginTop: insets.top + 24,
            transform: [{translateY: shown.interpolate({inputRange: [0, 1], outputRange: [320, 0]})}],
          },
        ]}>
        <View style={[styles.handle, {backgroundColor: colors.outline}]} />
        <ScrollView
          bounces={false}
          style={styles.shrink}
          contentContainerStyle={{paddingBottom: insets.bottom + 16}}>
          {children}
        </ScrollView>
      </Animated.View>
    </View>
  );
}

type DialogProps = OverlayProps & {title: string; actions?: React.ReactNode};

export function Dialog({title, onDismiss, actions, children}: DialogProps) {
  const colors = useColors();
  const insets = useSafeAreaInsets();
  const shown = useEntrance();
  const keyboard = useKeyboardHeight();
  useBack(onDismiss);
  return (
    <View
      style={[
        StyleSheet.absoluteFill,
        styles.dialogHost,
        {paddingTop: insets.top + 24, paddingBottom: Math.max(insets.bottom, keyboard) + 24},
      ]}
      accessibilityViewIsModal>
      <Scrim shown={shown} onPress={onDismiss} />
      <Animated.View
        style={[
          styles.dialog,
          {
            backgroundColor: colors.containerHigh,
            opacity: shown,
            transform: [{scale: shown.interpolate({inputRange: [0, 1], outputRange: [0.94, 1]})}],
          },
        ]}>
        <Text style={type.headline}>{title}</Text>
        <ScrollView
          style={styles.shrink}
          contentContainerStyle={styles.dialogBody}
          keyboardShouldPersistTaps="handled">
          {children}
        </ScrollView>
        {actions && <View style={styles.actions}>{actions}</View>}
      </Animated.View>
    </View>
  );
}

const styles = StyleSheet.create({
  scrim: {backgroundColor: 'rgba(0,0,0,0.5)'},
  shrink: {flexGrow: 0, flexShrink: 1},
  sheetHost: {justifyContent: 'flex-end', alignItems: 'center'},
  sheet: {
    width: '100%',
    maxWidth: 640,
    flexShrink: 1,
    borderTopLeftRadius: 28,
    borderTopRightRadius: 28,
    overflow: 'hidden',
  },
  handle: {alignSelf: 'center', width: 32, height: 4, borderRadius: 2, marginVertical: 18},
  dialogHost: {justifyContent: 'center', alignItems: 'center', paddingHorizontal: 28},
  dialog: {
    width: '100%',
    maxWidth: 520,
    flexShrink: 1,
    borderRadius: 28,
    padding: 24,
  },
  dialogBody: {paddingTop: 16},
  actions: {flexDirection: 'row', justifyContent: 'flex-end', gap: 4, marginTop: 16, marginRight: -8},
});
