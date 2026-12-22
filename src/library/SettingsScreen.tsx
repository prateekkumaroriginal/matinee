import React, {useCallback, useState} from 'react';
import {ScrollView, StyleSheet, View} from 'react-native';
import {useSafeAreaInsets} from 'react-native-safe-area-context';
import {accentNames, colorsFor} from '../lib/colors';
import {clearHistory} from '../stores/history';
import {changeSettings, orientationLabels, themeLabels, useSettings, type Settings} from '../stores/settings';
import {Button, Icon, IconButton, Text, Touchable} from '../ui/basics';
import {Switch} from '../ui/controls';
import {Dialog, useBack} from '../ui/overlays';
import {type, useColors, useIsDark} from '../ui/theme';
import {Choice} from './sheets';

const skipLabels = Object.fromEntries([5, 10, 15, 20, 30, 60].map(s => [s, `${s} seconds`]));

export function SettingsScreen({onBack}: {onBack: () => void}) {
  const colors = useColors();
  const insets = useSafeAreaInsets();
  const {orientation, seekStepSec, theme} = useSettings();
  const [open, setOpen] = useState<'orientation' | 'skip' | 'theme' | 'clear' | null>(null);
  const close = useCallback(() => setOpen(null), []);
  useBack(onBack);

  return (
    <View style={[styles.fill, {backgroundColor: colors.surface, paddingTop: insets.top}]}>
      <View style={styles.bar}>
        <IconButton icon="arrow_back" label="Back" onPress={onBack} />
        <Text accessibilityRole="header" style={type.titleLarge}>
          Settings
        </Text>
      </View>
      <ScrollView contentContainerStyle={[styles.page, {paddingBottom: insets.bottom + 32}]}>
        <Section title="Playback">
          <Toggle name="resume" label="Resume where I left off" />
          <Toggle name="autoNext" label="Play the next video automatically" />
          <Toggle
            name="pipOnHome"
            label="Shrink to a floating window on Home"
            detail="Off: playback pauses, or carries on as sound if background play is on"
          />
          <Toggle
            name="background"
            label="Background play"
            detail="Keep the sound going when you leave the player"
          />
          <Toggle name="rememberSpeed" label="Remember playback speed" />
          <Line
            label="Screen rotation"
            detail={orientationLabels[orientation]}
            onPress={() => setOpen('orientation')}
          />
          <Toggle
            name="softwareDecoder"
            label="Software video decoder"
            detail="Slower and uses more battery. Try it if a video shows glitches."
          />
        </Section>
        <Section title="Gestures">
          <Toggle name="gestureSeek" label="Swipe sideways to seek" />
          <Toggle name="gestureBrightness" label="Swipe left side for brightness" />
          <Toggle name="gestureVolume" label="Swipe right side for volume" />
          <Toggle name="gestureDoubleTap" label="Double-tap to skip or pause" />
          <Toggle name="gestureHoldSpeed" label="Hold for double speed" />
          <Toggle name="gestureZoom" label="Pinch to zoom" />
          <Line label="Double-tap skip" detail={`${seekStepSec} seconds`} onPress={() => setOpen('skip')} />
        </Section>
        <Section title="Appearance">
          <Line label="Theme" detail={themeLabels[theme]} onPress={() => setOpen('theme')} />
          <AccentPicker />
        </Section>
        <Section title="Library">
          <Line
            label="Clear watch history"
            detail="Also forgets where each video stopped"
            onPress={() => setOpen('clear')}
          />
        </Section>
      </ScrollView>
      {open === 'orientation' && (
        <PickDialog
          title="Screen rotation"
          options={orientationLabels}
          value={orientation}
          onPick={value => changeSettings({orientation: value})}
          onDismiss={close}
        />
      )}
      {open === 'skip' && (
        <PickDialog
          title="Double-tap skip"
          options={skipLabels}
          value={String(seekStepSec)}
          onPick={value => changeSettings({seekStepSec: Number(value)})}
          onDismiss={close}
        />
      )}
      {open === 'theme' && (
        <PickDialog
          title="Theme"
          options={themeLabels}
          value={theme}
          onPick={value => changeSettings({theme: value})}
          onDismiss={close}
        />
      )}
      {open === 'clear' && (
        <Dialog
          title="Clear watch history?"
          onDismiss={close}
          actions={
            <>
              <Button kind="text" label="Cancel" onPress={close} />
              <Button
                kind="text"
                label="Clear history"
                onPress={() => {
                  clearHistory();
                  close();
                }}
              />
            </>
          }>
          <Text style={[type.bodyMedium, {color: colors.onSurfaceVariant}]}>
            Every video goes back to the start, and subtitles you attached are detached. The videos themselves
            are not touched.
          </Text>
        </Dialog>
      )}
    </View>
  );
}

function Section({title, children}: {title: string; children: React.ReactNode}) {
  const colors = useColors();
  return (
    <>
      <Text accessibilityRole="header" style={[type.titleSmall, styles.section, {color: colors.primary}]}>
        {title}
      </Text>
      {children}
    </>
  );
}

function AccentPicker() {
  const colors = useColors();
  const dark = useIsDark();
  const accent = useSettings(s => s.accent);
  return (
    <View style={styles.accents}>
      <Text>Accent color</Text>
      <Text style={[type.bodyMedium, {color: colors.onSurfaceVariant}]}>{accent}</Text>
      <View accessibilityRole="radiogroup" style={styles.swatches}>
        {accentNames.map(name => {
          const {primary, onPrimary} = colorsFor(name, dark);
          const selected = name === accent;
          return (
            <Touchable
              key={name}
              borderless
              accessibilityRole="radio"
              accessibilityLabel={name}
              accessibilityState={{selected}}
              onPress={() => changeSettings({accent: name})}
              style={styles.swatchTarget}>
              <View style={[styles.swatch, {backgroundColor: primary}]}>
                {selected && <Icon name="check" size={22} color={onPrimary} />}
              </View>
            </Touchable>
          );
        })}
      </View>
    </View>
  );
}

type SwitchName = {[K in keyof Settings]: Settings[K] extends boolean ? K : never}[keyof Settings];

function Toggle({name, label, detail}: {name: SwitchName; label: string; detail?: string}) {
  const value = useSettings(s => s[name]);
  return (
    <Line label={label} detail={detail} checked={value} onPress={() => changeSettings({[name]: !value})} />
  );
}

type PickDialogProps<T extends string> = {
  title: string;
  options: Record<T, string>;
  value: T;
  onPick: (value: T) => void;
  onDismiss: () => void;
};

function PickDialog<T extends string>({title, options, value, onPick, onDismiss}: PickDialogProps<T>) {
  return (
    <Dialog title={title} onDismiss={onDismiss}>
      <View style={styles.choices}>
        {(Object.keys(options) as T[]).map(option => (
          <Choice
            key={option}
            label={options[option]}
            selected={option === value}
            onPress={() => {
              onPick(option);
              onDismiss();
            }}
          />
        ))}
      </View>
    </Dialog>
  );
}

type LineProps = {label: string; detail?: string; checked?: boolean; onPress: () => void};

function Line({label, detail, checked, onPress}: LineProps) {
  const colors = useColors();
  return (
    <Touchable
      accessibilityRole={checked === undefined ? 'button' : 'switch'}
      accessibilityLabel={label}
      accessibilityHint={detail}
      accessibilityState={checked === undefined ? undefined : {checked}}
      onPress={onPress}
      style={styles.line}>
      <View style={styles.fill}>
        <Text>{label}</Text>
        {detail && <Text style={[type.bodyMedium, {color: colors.onSurfaceVariant}]}>{detail}</Text>}
      </View>
      {checked !== undefined && <Switch value={checked} />}
    </Touchable>
  );
}

const styles = StyleSheet.create({
  fill: {flex: 1},
  bar: {height: 64, flexDirection: 'row', alignItems: 'center', paddingHorizontal: 4, gap: 8},
  page: {width: '100%', maxWidth: 640, alignSelf: 'center'},
  section: {paddingHorizontal: 20, paddingTop: 24, paddingBottom: 4},
  line: {
    minHeight: 56,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 16,
    paddingHorizontal: 20,
    paddingVertical: 10,
  },
  // Lines the options up with the dialog's title while the ripple reaches its edges.
  choices: {marginHorizontal: -24},
  accents: {paddingHorizontal: 20, paddingVertical: 10},
  swatches: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    width: 4 * 52 + 3 * 12,
    gap: 12,
    marginTop: 6,
    marginLeft: -8,
  },
  swatchTarget: {width: 52, height: 52, alignItems: 'center', justifyContent: 'center'},
  swatch: {width: 36, height: 36, borderRadius: 18, alignItems: 'center', justifyContent: 'center'},
});
