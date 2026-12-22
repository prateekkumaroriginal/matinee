import React, {useEffect, useState} from 'react';
import {Animated, Pressable, ScrollView, StyleSheet, View} from 'react-native';
import {useSafeAreaInsets} from 'react-native-safe-area-context';
import {formatSpeed, formatTime} from '../lib/format';
import {audioDetail, trackTitle, videoDetail} from '../lib/tracks';
import type {Track} from '../native/NativeMatinee';
import Matinee from '../native/NativeMatinee';
import {useCurrentItem, usePlayer, useProgress, useQueue} from '../stores/playback';
import {changeSettings, useSettings} from '../stores/settings';
import {Button, Chip, Icon, IconButton, Text, Touchable} from '../ui/basics';
import {Slider, Switch} from '../ui/controls';
import type {IconName} from '../ui/glyphs';
import {numbers, type, useColors} from '../ui/theme';
import {changeFit, fitLabels, fits, openPanel, usePlayerUi, type Panel} from './ui';

export const SIDE_PANEL_WIDTH = 372;
export const BOTTOM_PANEL_FRACTION = 0.6;

const panels: Record<Panel, {title: string; Content: React.ComponentType}> = {
  audio: {title: 'Audio track', Content: AudioPanel},
  subtitles: {title: 'Subtitles', Content: SubtitlePanel},
  speed: {title: 'Playback speed', Content: SpeedPanel},
  sleep: {title: 'Sleep timer', Content: SleepPanel},
  equalizer: {title: 'Equalizer', Content: EqualizerPanel},
  queue: {title: 'Up next', Content: QueuePanel},
  info: {title: 'Video details', Content: InfoPanel},
  more: {title: 'More', Content: MorePanel},
};

type PanelHostProps = {shown: Animated.Value; panel: Panel; width: number; height: number};

/** Slides in beside the picture in landscape and below it in portrait, so the video stays visible. */
export function PanelHost({shown, panel, width, height}: PanelHostProps) {
  const colors = useColors();
  const insets = useSafeAreaInsets();
  const beside = width > height;
  const {title, Content} = panels[panel];
  const slide = shown.interpolate({inputRange: [0, 1], outputRange: [120, 0]});
  return (
    <Animated.View
      style={[
        styles.panel,
        {backgroundColor: colors.container, opacity: shown},
        beside
          ? [
              styles.beside,
              {
                paddingRight: insets.right,
                paddingTop: insets.top,
                paddingBottom: insets.bottom,
                transform: [{translateX: slide}],
              },
            ]
          : [styles.below, {maxHeight: height * BOTTOM_PANEL_FRACTION, transform: [{translateY: slide}]}],
      ]}>
      {/* Takes the touches that miss a control, which would otherwise reach the video. */}
      <Pressable accessible={false} style={StyleSheet.absoluteFill} />
      <View style={styles.header}>
        {panel === 'info' && <IconButton icon="arrow_back" label="Back" onPress={() => openPanel('more')} />}
        <Text accessibilityRole="header" style={[type.titleMedium, styles.fill]}>
          {title}
        </Text>
        <IconButton icon="close" label="Close" onPress={() => openPanel(null)} />
      </View>
      <ScrollView key={panel} style={styles.scroll} contentContainerStyle={styles.content}>
        <Content />
      </ScrollView>
    </Animated.View>
  );
}

// ---- Pieces ----

type OptionProps = {
  title: string;
  detail?: string;
  selected: boolean;
  disabled?: boolean;
  onPress: () => void;
};

function Option({title, detail, selected, disabled, onPress}: OptionProps) {
  const colors = useColors();
  return (
    <Touchable
      accessibilityRole="radio"
      accessibilityLabel={title}
      accessibilityHint={detail}
      accessibilityState={{selected, disabled}}
      disabled={disabled}
      onPress={onPress}
      style={styles.option}>
      <View style={styles.fill}>
        <Text numberOfLines={2} style={selected && {color: colors.primary}}>
          {title}
        </Text>
        {detail && <Text style={[type.bodySmall, {color: colors.onSurfaceVariant}]}>{detail}</Text>}
      </View>
      {selected && <Icon name="check" color={colors.primary} />}
    </Touchable>
  );
}

type SwitchedProps = {label: string; icon?: IconName; value: boolean; onChange: (value: boolean) => void};

function Switched({label, icon, value, onChange}: SwitchedProps) {
  const colors = useColors();
  return (
    <Touchable
      accessibilityRole="switch"
      accessibilityLabel={label}
      accessibilityState={{checked: value}}
      onPress={() => onChange(!value)}
      style={styles.switched}>
      {icon && <Icon name={icon} color={colors.onSurfaceVariant} />}
      <Text style={styles.fill}>{label}</Text>
      <Switch value={value} />
    </Touchable>
  );
}

function Heading({children}: {children: string}) {
  const colors = useColors();
  return (
    <Text accessibilityRole="header" style={[type.label, styles.heading, {color: colors.onSurfaceVariant}]}>
      {children}
    </Text>
  );
}

function Hint({children}: {children: string}) {
  const colors = useColors();
  return <Text style={[type.bodyMedium, styles.hint, {color: colors.onSurfaceVariant}]}>{children}</Text>;
}

type LabelledProps = {
  label: string;
  text: string;
  value: number;
  min: number;
  max: number;
  onChange: (value: number) => void;
};

function Labelled({label, text, ...slider}: LabelledProps) {
  const colors = useColors();
  return (
    <View style={styles.labelled}>
      <View style={styles.row}>
        <Text style={styles.fill}>{label}</Text>
        <Text style={[numbers(15), {color: colors.onSurfaceVariant}]}>{text}</Text>
      </View>
      <Slider label={label} valueText={text} {...slider} />
    </View>
  );
}

const percent = (value: number) => `${Math.round(value * 100)}%`;
const signed = (value: number, digits: number) =>
  (value > 0 ? '+' : value < 0 ? '−' : '') + Math.abs(value).toFixed(digits);

function useTracks(kind: 'video' | 'audio' | 'text'): Track[] {
  return usePlayer(s => s.tracks).filter(t => t.type === kind);
}

// ---- Panels ----

function AudioPanel() {
  const tracks = useTracks('audio');
  if (tracks.length === 0) {
    return <Hint>This video has no sound.</Hint>;
  }
  return tracks.map((track, i) => (
    <Option
      key={track.index}
      title={trackTitle(track, i)}
      detail={audioDetail(track) + (track.supported ? '' : ' · not supported by this phone')}
      selected={track.selected}
      disabled={!track.supported}
      onPress={() => Matinee.selectTrack(track.index)}
    />
  ));
}

const subtitleColors = {
  White: '#FFFFFF',
  Yellow: '#FFE14D',
  Green: '#7CE38B',
  Blue: '#6FD3FF',
  Grey: '#BFC4CC',
};
/** "#FFE14D" as Android's signed 32-bit number, fully opaque. */
// eslint-disable-next-line no-bitwise
const toAndroidColor = (hex: string) => 0xff000000 | parseInt(hex.slice(1), 16) | 0;

function SubtitlePanel() {
  const colors = useColors();
  const tracks = useTracks('text');
  const delay = usePlayer(s => s.subtitleDelayMs);
  const {subSize, subBottom, subBackground, subBold, subColor} = useSettings();
  const shift = (ms: number) => Matinee.setSubtitleDelay(ms);
  return (
    <>
      <Option
        title="Off"
        selected={!tracks.some(t => t.selected)}
        onPress={() => Matinee.turnSubtitlesOff()}
      />
      {tracks.map((track, i) => (
        <Option
          key={track.index}
          title={trackTitle(track, i)}
          selected={track.selected}
          disabled={!track.supported}
          onPress={() => Matinee.selectTrack(track.index)}
        />
      ))}
      <View style={styles.addFile}>
        <Button kind="text" icon="add" label="Add subtitle file" onPress={() => Matinee.pickSubtitle()} />
      </View>

      <Heading>Timing</Heading>
      <View style={styles.timing}>
        <IconButton icon="remove" label="Show subtitles earlier" onPress={() => shift(delay - 100)} />
        <View style={styles.timingValue}>
          <Text style={[numbers(20), styles.timingNumber]}>{`${signed(delay / 1000, 1)} s`}</Text>
          <Text style={[type.bodySmall, {color: colors.onSurfaceVariant}]}>
            {delay === 0
              ? 'In sync with the file'
              : `${delay > 0 ? 'Later' : 'Earlier'}, from the next line on`}
          </Text>
        </View>
        <IconButton icon="add" label="Show subtitles later" onPress={() => shift(delay + 100)} />
      </View>
      <View style={[styles.timing, styles.spread]}>
        <Button kind="text" label="−1 s" onPress={() => shift(delay - 1000)} />
        <Button kind="text" label="Reset" disabled={delay === 0} onPress={() => shift(0)} />
        <Button kind="text" label="+1 s" onPress={() => shift(delay + 1000)} />
      </View>

      <Heading>Appearance</Heading>
      <Labelled
        label="Size"
        text={percent(subSize)}
        value={subSize}
        min={0.5}
        max={2.5}
        onChange={value => changeSettings({subSize: value})}
      />
      <Labelled
        label="Height above the bottom"
        text={percent(subBottom)}
        value={subBottom}
        min={0}
        max={0.5}
        onChange={value => changeSettings({subBottom: value})}
      />
      <Labelled
        label="Background"
        text={percent(subBackground)}
        value={subBackground}
        min={0}
        max={1}
        onChange={value => changeSettings({subBackground: value})}
      />
      <Switched label="Bold" value={subBold} onChange={value => changeSettings({subBold: value})} />
      <View accessibilityRole="radiogroup" style={styles.subtitleColors}>
        {Object.entries(subtitleColors).map(([name, hex]) => {
          const selected = subColor === toAndroidColor(hex);
          return (
            <Touchable
              key={name}
              borderless
              accessibilityRole="radio"
              accessibilityLabel={`${name} subtitles`}
              accessibilityState={{selected}}
              onPress={() => changeSettings({subColor: toAndroidColor(hex)})}
              style={styles.swatchTarget}>
              <View style={[styles.ring, {borderColor: selected ? colors.primary : 'transparent'}]}>
                <View style={[styles.swatch, {backgroundColor: hex}]} />
              </View>
            </Touchable>
          );
        })}
      </View>
    </>
  );
}

const speeds = [0.5, 0.75, 1, 1.25, 1.5, 1.75, 2, 3];

function SpeedPanel() {
  const speed = usePlayer(s => s.speed);
  return (
    <>
      <Labelled
        label="Speed"
        text={formatSpeed(speed)}
        value={speed}
        min={0.25}
        max={4}
        onChange={value => Matinee.setSpeed(Math.round(value * 20) / 20)}
      />
      <View style={styles.chips}>
        {speeds.map(s => (
          <Chip key={s} label={formatSpeed(s)} selected={speed === s} onPress={() => Matinee.setSpeed(s)} />
        ))}
      </View>
      <Hint>Voices keep their pitch. To speed up for a moment, hold a finger on the video.</Hint>
    </>
  );
}

function SleepPanel() {
  const sleepAt = usePlayer(s => s.sleepAt);
  const atEnd = usePlayer(s => s.sleepAtEnd);
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, []);
  const andClose = (action: () => void) => () => {
    action();
    openPanel(null);
  };
  return (
    <>
      {sleepAt > 0 && <Hint>{`Pausing in ${formatTime(Math.max(sleepAt - now, 0))}`}</Hint>}
      <Option title="Off" selected={sleepAt === 0 && !atEnd} onPress={() => Matinee.cancelSleep()} />
      <Option
        title="When this video ends"
        selected={atEnd}
        onPress={andClose(() => Matinee.sleepAtEndOfVideo())}
      />
      {[15, 30, 45, 60, 90].map(minutes => (
        <Option
          key={minutes}
          title={`In ${minutes} minutes`}
          selected={false}
          onPress={andClose(() => Matinee.sleepIn(minutes))}
        />
      ))}
    </>
  );
}

const bandName = (hz: number) => (hz >= 1000 ? `${Number((hz / 1000).toFixed(1))} kHz` : `${hz} Hz`);

function EqualizerPanel() {
  const [fx] = useState(() => Matinee.getAudioEffects());
  const {eqEnabled, eqPreset, eqBands, bassBoost} = useSettings();
  if (!fx.hasEqualizer) {
    return <Hint>This phone doesn't offer an equalizer to apps.</Hint>;
  }
  const saved = eqBands.split(',').map(Number);
  const levels = fx.bands.map((_, i) => saved[i] || 0);
  return (
    <>
      <Switched
        label="Use equalizer"
        value={eqEnabled}
        onChange={value => changeSettings({eqEnabled: value})}
      />
      <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.presets}>
        {fx.presets.map((name, i) => (
          <Chip
            key={name}
            label={name}
            selected={eqPreset === i}
            onPress={() => Matinee.applyEqualizerPreset(i)}
          />
        ))}
      </ScrollView>
      {fx.bands.map((hz, i) => (
        <Labelled
          key={hz}
          label={bandName(hz)}
          text={`${signed(Math.round(levels[i] / 100), 0)} dB`}
          value={levels[i]}
          min={fx.min}
          max={fx.max}
          onChange={value =>
            changeSettings({
              eqBands: levels.map((level, at) => (at === i ? Math.round(value) : level)).join(','),
              eqPreset: -1,
              eqEnabled: true,
            })
          }
        />
      ))}
      {fx.hasBass && (
        <Labelled
          label="Bass boost"
          text={percent(bassBoost / 1000)}
          value={bassBoost}
          min={0}
          max={1000}
          onChange={value => changeSettings({bassBoost: Math.round(value), eqEnabled: true})}
        />
      )}
    </>
  );
}

function QueuePanel() {
  const items = useQueue(s => s.items);
  const index = usePlayer(s => s.index);
  return items.map((item, i) => (
    <Option
      key={`${i} ${item.uri}`}
      title={item.title}
      selected={i === index}
      onPress={() => {
        Matinee.jumpTo(i);
        openPanel(null);
      }}
    />
  ));
}

function InfoPanel() {
  const item = useCurrentItem();
  const duration = useProgress(s => s.durationMs);
  const video = useTracks('video')[0];
  const audio = useTracks('audio');
  const text = useTracks('text');
  return (
    <>
      <InfoLine label="Title" value={item?.title ?? ''} />
      <InfoLine label="Location" value={item?.path ?? item?.uri ?? ''} />
      <InfoLine label="Length" value={formatTime(duration)} />
      {video && <InfoLine label="Video" value={videoDetail(video)} />}
      {audio.map((track, i) => (
        <InfoLine
          key={track.index}
          label={`Audio ${i + 1}`}
          value={`${trackTitle(track, i)} · ${audioDetail(track)}`}
        />
      ))}
      {text.map((track, i) => (
        <InfoLine key={track.index} label={`Subtitle ${i + 1}`} value={trackTitle(track, i)} />
      ))}
    </>
  );
}

function InfoLine({label, value}: {label: string; value: string}) {
  const colors = useColors();
  return (
    <View style={styles.info}>
      <Text style={[type.labelSmall, {color: colors.onSurfaceVariant}]}>{label}</Text>
      <Text style={type.bodyMedium}>{value}</Text>
    </View>
  );
}

function MorePanel() {
  const colors = useColors();
  const fit = usePlayerUi(s => s.fit);
  const shuffle = useSettings(s => s.shuffle);
  const hasQueue = useQueue(s => s.items.length > 1);
  return (
    <>
      <Touchable accessibilityLabel="Video details" onPress={() => openPanel('info')} style={styles.switched}>
        <Icon name="info" color={colors.onSurfaceVariant} />
        <Text>Video details</Text>
      </Touchable>
      {hasQueue && (
        <Switched
          icon="shuffle"
          label="Shuffle"
          value={shuffle}
          onChange={value => changeSettings({shuffle: value})}
        />
      )}
      <Heading>Picture size</Heading>
      {fits.map(f => (
        <Option key={f} title={fitLabels[f]} selected={fit === f} onPress={() => changeFit(f)} />
      ))}
    </>
  );
}

const styles = StyleSheet.create({
  fill: {flex: 1},
  row: {flexDirection: 'row', alignItems: 'center'},
  panel: {position: 'absolute', right: 0, bottom: 0, overflow: 'hidden', borderTopLeftRadius: 20},
  beside: {top: 0, width: SIDE_PANEL_WIDTH, borderBottomLeftRadius: 20},
  below: {left: 0, borderTopRightRadius: 20},
  header: {flexDirection: 'row', alignItems: 'center', paddingLeft: 20, paddingRight: 8, paddingTop: 8},
  scroll: {flexGrow: 0, flexShrink: 1},
  content: {paddingBottom: 20},
  option: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    minHeight: 48,
    paddingHorizontal: 20,
    paddingVertical: 10,
  },
  switched: {flexDirection: 'row', alignItems: 'center', gap: 16, minHeight: 52, paddingHorizontal: 20},
  heading: {paddingHorizontal: 20, paddingTop: 18, paddingBottom: 4},
  hint: {paddingHorizontal: 20, paddingVertical: 12},
  labelled: {paddingHorizontal: 20, paddingTop: 10},
  addFile: {alignItems: 'flex-start', paddingHorizontal: 8},
  timing: {flexDirection: 'row', alignItems: 'center', paddingHorizontal: 12},
  timingValue: {flex: 1, alignItems: 'center'},
  timingNumber: {lineHeight: 28},
  spread: {justifyContent: 'space-between'},
  subtitleColors: {flexDirection: 'row', gap: 6, paddingHorizontal: 14, paddingVertical: 8},
  swatchTarget: {width: 48, height: 48, alignItems: 'center', justifyContent: 'center'},
  ring: {padding: 3, borderWidth: 2, borderRadius: 20},
  swatch: {width: 28, height: 28, borderRadius: 14},
  chips: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: 8,
    rowGap: 14,
    paddingHorizontal: 20,
    paddingVertical: 6,
  },
  presets: {gap: 8, paddingHorizontal: 20, paddingVertical: 8},
  info: {paddingHorizontal: 20, paddingVertical: 6},
});
