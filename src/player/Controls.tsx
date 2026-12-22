import React, {useState} from 'react';
import {ScrollView, StyleSheet, View} from 'react-native';
import {useSafeAreaInsets} from 'react-native-safe-area-context';
import {formatSpeed, formatTime} from '../lib/format';
import Matinee from '../native/NativeMatinee';
import {useCurrentItem, usePlayer, useProgress, useQueue} from '../stores/playback';
import {changeSettings, loopLabels, useSettings, type LoopMode} from '../stores/settings';
import {Icon, Text, Touchable} from '../ui/basics';
import type {IconName} from '../ui/glyphs';
import {numbers, type, useColors} from '../ui/theme';
import {SeekBar} from './SeekBar';
import {changeFit, fitLabels, fits, flashText, openPanel, setUi, touch, usePlayerUi} from './ui';

const canFloat = Matinee.canFloat();
const loopModes = Object.keys(loopLabels) as LoopMode[];

export function Controls({onBack}: {onBack: () => void}) {
  return (
    <View pointerEvents="box-none" style={styles.fill}>
      <TopBar onBack={onBack} />
      <View pointerEvents="none" style={styles.fill} />
      <BottomBar />
    </View>
  );
}

function TopBar({onBack}: {onBack: () => void}) {
  const insets = useSafeAreaInsets();
  const title = useCurrentItem()?.title;
  const hasQueue = useQueue(s => s.items.length > 1);
  return (
    <View
      style={[
        styles.top,
        {paddingTop: insets.top + 6, paddingLeft: insets.left + 8, paddingRight: insets.right + 8},
      ]}>
      <View style={styles.row}>
        <Tool icon="arrow_back" label="Back" onPress={onBack} />
        <Text numberOfLines={1} style={[type.titleMedium, styles.title]}>
          {title}
        </Text>
        <Tool icon="audiotrack" label="Audio track" onPress={() => openPanel('audio')} />
        <Tool icon="subtitles" label="Subtitles" onPress={() => openPanel('subtitles')} />
        {hasQueue && <Tool icon="queue_music" label="Up next" onPress={() => openPanel('queue')} />}
        <Tool icon="more_vert" label="More" onPress={() => openPanel('more')} />
      </View>
      <QuickTools />
    </View>
  );
}

function QuickTools() {
  const speed = usePlayer(s => s.speed);
  const muted = usePlayer(s => s.muted);
  const loopStart = usePlayer(s => s.loopStartMs);
  const loopEnd = usePlayer(s => s.loopEndMs);
  const sleeping = usePlayer(s => s.sleepAt > 0 || s.sleepAtEnd);
  const background = useSettings(s => s.background);
  const loop = useSettings(s => s.loop);
  const eqEnabled = useSettings(s => s.eqEnabled);
  const software = useSettings(s => s.softwareDecoder);
  return (
    <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.tools}>
      <Tool icon="screen_rotation" label="Rotate screen" onPress={() => touch(Matinee.rotate)} />
      <Tool
        icon="speed"
        label="Playback speed"
        on={speed !== 1}
        text={speed === 1 ? undefined : formatSpeed(speed)}
        onPress={() => openPanel('speed')}
      />
      <Tool
        icon="headphones"
        label="Background play"
        on={background}
        onPress={() =>
          touch(() => {
            changeSettings({background: !background});
            flashText(background ? 'Background play off' : 'Background play on');
          })
        }
      />
      <Tool
        icon={muted ? 'volume_off' : 'volume_up'}
        label={muted ? 'Unmute' : 'Mute'}
        on={muted}
        onPress={() => touch(Matinee.toggleMute)}
      />
      <Tool
        icon={loop === 'One' ? 'repeat_one' : 'repeat'}
        label="Repeat"
        on={loop !== 'Off'}
        onPress={() =>
          touch(() => {
            const next = loopModes[(loopModes.indexOf(loop) + 1) % loopModes.length];
            changeSettings({loop: next});
            flashText(`Repeat: ${loopLabels[next].toLowerCase()}`);
          })
        }
      />
      <Tool
        text={loopStart >= 0 && loopEnd < 0 ? 'A–?' : 'A–B'}
        label="Repeat a section"
        on={loopStart >= 0}
        onPress={() => touch(Matinee.cycleSectionLoop)}
      />
      <Tool icon="graphic_eq" label="Equalizer" on={eqEnabled} onPress={() => openPanel('equalizer')} />
      <Tool icon="bedtime" label="Sleep timer" on={sleeping} onPress={() => openPanel('sleep')} />
      <Tool
        text={software ? 'SW' : 'HW'}
        label="Switch decoder"
        on={software}
        onPress={() =>
          touch(() => {
            Matinee.setSoftwareDecoder(!software);
            flashText(software ? 'Hardware decoder' : 'Software decoder');
          })
        }
      />
    </ScrollView>
  );
}

function BottomBar() {
  const insets = useSafeAreaInsets();
  const fit = usePlayerUi(s => s.fit);
  const hasNext = usePlayer(s => s.hasNext);
  return (
    <View
      style={[
        styles.bottom,
        {paddingBottom: insets.bottom + 10, paddingLeft: insets.left + 16, paddingRight: insets.right + 16},
      ]}>
      <View style={[styles.row, styles.times]}>
        <Position />
        <SeekBar />
        <Length />
      </View>
      <View style={styles.row}>
        <View style={[styles.row, styles.fill]}>
          <Tool
            icon="lock"
            label="Lock the screen"
            onPress={() => setUi({locked: true, unlockVisible: true})}
          />
        </View>
        <Tool icon="skip_previous" size={34} label="Previous" onPress={() => touch(Matinee.previous)} />
        <PlayButton />
        <Tool
          icon="skip_next"
          size={34}
          label="Next"
          disabled={!hasNext}
          onPress={() => touch(Matinee.next)}
        />
        <View style={[styles.row, styles.fill, styles.end]}>
          <Tool
            icon="aspect_ratio"
            label={`Picture size: ${fitLabels[fit]}`}
            on={fit !== 'Fit'}
            onPress={() => touch(() => changeFit(fits[(fits.indexOf(fit) + 1) % fits.length]))}
          />
          {canFloat && (
            <Tool icon="picture_in_picture_alt" label="Floating window" onPress={Matinee.floatWindow} />
          )}
        </View>
      </View>
    </View>
  );
}

function PlayButton() {
  const colors = useColors();
  const ended = usePlayer(s => s.ended);
  const playing = usePlayer(s => s.playWhenReady && !s.ended && !s.error);
  return (
    <View style={[styles.play, {backgroundColor: colors.primary}]}>
      <Touchable
        accessibilityLabel={playing ? 'Pause' : 'Play'}
        onPress={() => touch(Matinee.togglePlay)}
        style={styles.playInside}>
        <Icon name={ended ? 'replay' : playing ? 'pause' : 'play_arrow'} size={36} color={colors.onPrimary} />
      </Touchable>
    </View>
  );
}

function Position() {
  const seconds = useProgress(s => Math.floor(s.positionMs / 1000));
  return <Text style={[numbers(14), styles.white]}>{formatTime(seconds * 1000)}</Text>;
}

/** The video's length, or what is left of it after a tap. */
function Length() {
  const [remaining, setRemaining] = useState(false);
  const text = useProgress(({positionMs, durationMs}) =>
    remaining ? `−${formatTime(durationMs - positionMs)}` : formatTime(durationMs),
  );
  return (
    <Touchable
      accessibilityLabel={text}
      accessibilityHint="Switch between length and time left"
      hitSlop={10}
      onPress={() => setRemaining(!remaining)}>
      <Text style={[numbers(14), styles.white]}>{text}</Text>
    </Touchable>
  );
}

type ToolProps = {
  label: string;
  icon?: IconName;
  text?: string;
  on?: boolean;
  size?: number;
  disabled?: boolean;
  onPress: () => void;
};

/** A white button over the picture, lit in the accent colour while what it does is switched on. */
function Tool({label, icon, text, on, size, disabled, onPress}: ToolProps) {
  const colors = useColors();
  const color = on ? colors.primary : 'white';
  return (
    <Touchable
      borderless
      accessibilityLabel={label}
      accessibilityState={{selected: on, disabled}}
      disabled={disabled}
      onPress={() => onPress()}
      style={[styles.tool, disabled && styles.disabled]}>
      {icon && <Icon name={icon} size={size} color={color} />}
      {text && <Text style={[numbers(14), {color}]}>{text}</Text>}
    </Touchable>
  );
}

const styles = StyleSheet.create({
  fill: {flex: 1},
  white: {color: 'white'},
  row: {flexDirection: 'row', alignItems: 'center'},
  end: {justifyContent: 'flex-end'},
  title: {flex: 1, color: 'white', paddingHorizontal: 6},
  top: {
    paddingBottom: 20,
    backgroundImage: 'linear-gradient(to bottom, rgba(0,0,0,0.72), rgba(0,0,0,0))',
  },
  tools: {gap: 2, alignItems: 'center'},
  bottom: {
    paddingTop: 24,
    backgroundImage: 'linear-gradient(to bottom, rgba(0,0,0,0), rgba(0,0,0,0.78))',
  },
  times: {gap: 12},
  play: {width: 60, height: 60, borderRadius: 30, overflow: 'hidden', marginHorizontal: 14},
  playInside: {flex: 1, alignItems: 'center', justifyContent: 'center'},
  tool: {
    minWidth: 48,
    height: 48,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 6,
    paddingHorizontal: 7,
  },
  disabled: {opacity: 0.35},
});
