import React, {useState} from 'react';
import {Platform, StyleSheet, TextInput, ToastAndroid, View} from 'react-native';
import {formatSize, formatTime} from '../lib/format';
import type {Video} from '../native/NativeMatinee';
import Matinee from '../native/NativeMatinee';
import {forget, useHistory} from '../stores/history';
import {playItem, refreshLibrary, titleOf} from '../stores/library';
import {changeSettings, sortLabels, useSettings, type SortBy} from '../stores/settings';
import {Button, Icon, Text, Touchable} from '../ui/basics';
import {Radio} from '../ui/controls';
import type {IconName} from '../ui/glyphs';
import {Dialog, Sheet} from '../ui/overlays';
import {type, useColors} from '../ui/theme';

const directions: Record<SortBy, [string, string]> = {
  Name: ['A to Z', 'Z to A'],
  Date: ['Oldest first', 'Newest first'],
  Length: ['Shortest first', 'Longest first'],
  Size: ['Smallest first', 'Largest first'],
};

export function SortSheet({onDismiss}: {onDismiss: () => void}) {
  const colors = useColors();
  const sortBy = useSettings(s => s.sortBy);
  const descending = useSettings(s => s.sortDescending);
  const [up, down] = directions[sortBy];
  return (
    <Sheet onDismiss={onDismiss}>
      {(Object.keys(sortLabels) as SortBy[]).map(by => (
        <Choice
          key={by}
          label={sortLabels[by]}
          selected={sortBy === by}
          onPress={() => changeSettings({sortBy: by})}
        />
      ))}
      <View style={[styles.divider, {backgroundColor: colors.outlineVariant}]} />
      <Choice label={up} selected={!descending} onPress={() => changeSettings({sortDescending: false})} />
      <Choice label={down} selected={descending} onPress={() => changeSettings({sortDescending: true})} />
    </Sheet>
  );
}

export function Choice({label, selected, onPress}: {label: string; selected: boolean; onPress: () => void}) {
  return (
    <Touchable
      accessibilityRole="radio"
      accessibilityLabel={label}
      accessibilityState={{selected}}
      onPress={onPress}
      style={styles.choice}>
      <Radio selected={selected} />
      <Text>{label}</Text>
    </Touchable>
  );
}

function SheetRow({icon, label, onPress}: {icon: IconName; label: string; onPress: () => void}) {
  const colors = useColors();
  return (
    <Touchable accessibilityLabel={label} onPress={onPress} style={styles.row}>
      <Icon name={icon} color={colors.onSurfaceVariant} />
      <Text>{label}</Text>
    </Touchable>
  );
}

/** Android lets apps ask to rename or delete other apps' files from version 11 on. */
const canModify = Number(Platform.Version) >= 30;

/** What can be done with one video. */
export function VideoSheet({video, onDismiss}: {video: Video; onDismiss: () => void}) {
  const [view, setView] = useState<'menu' | 'rename' | 'details'>('menu');
  const watched = useHistory(s => Boolean(s[video.uri]?.playedAt));

  if (view === 'rename') {
    return <RenameDialog video={video} onDismiss={onDismiss} />;
  }
  if (view === 'details') {
    return <DetailsDialog video={video} onDismiss={onDismiss} />;
  }

  const remove = async () => {
    if (await Matinee.deleteVideo(video.uri)) {
      forget(video.uri);
      refreshLibrary();
    }
    onDismiss();
  };
  const andClose = (action: () => void) => () => {
    action();
    onDismiss();
  };

  return (
    <Sheet onDismiss={onDismiss}>
      <Text numberOfLines={2} style={[type.titleMedium, styles.heading]}>
        {titleOf(video)}
      </Text>
      <SheetRow
        icon="headphones"
        label="Play sound only"
        onPress={andClose(() => Matinee.playSoundOnly(playItem(video)))}
      />
      {watched && (
        <SheetRow icon="replay" label="Forget watch progress" onPress={andClose(() => forget(video.uri))} />
      )}
      <SheetRow
        icon="share"
        label="Share"
        onPress={andClose(() => Matinee.shareVideo(video.uri, video.mimeType))}
      />
      <SheetRow icon="info" label="Details" onPress={() => setView('details')} />
      {canModify && <SheetRow icon="edit" label="Rename" onPress={() => setView('rename')} />}
      {canModify && <SheetRow icon="delete" label="Delete" onPress={remove} />}
    </Sheet>
  );
}

function RenameDialog({video, onDismiss}: {video: Video; onDismiss: () => void}) {
  const title = titleOf(video);
  const [name, setName] = useState(title);
  const wanted = name.trim();

  const rename = async () => {
    const answer = await Matinee.renameVideo(video.uri, wanted + video.name.slice(title.length));
    if (answer === 'failed') {
      ToastAndroid.show("Couldn't rename. That name may already be taken.", ToastAndroid.LONG);
    }
    refreshLibrary();
    onDismiss();
  };

  return (
    <Dialog
      title="Rename video"
      onDismiss={onDismiss}
      actions={
        <>
          <Button kind="text" label="Cancel" onPress={onDismiss} />
          <Button kind="text" label="Rename" disabled={!wanted || wanted === title} onPress={rename} />
        </>
      }>
      <Field label="Name" value={name} onChange={text => setName(text.replace(/\//g, ' '))} />
    </Dialog>
  );
}

function DetailsDialog({video, onDismiss}: {video: Video; onDismiss: () => void}) {
  const added = new Date(video.addedAtSec * 1000);
  return (
    <Dialog
      title={video.name}
      onDismiss={onDismiss}
      actions={<Button kind="text" label="Close" onPress={onDismiss} />}>
      <Detail label="Folder" value={video.path.slice(0, video.path.lastIndexOf('/'))} />
      <Detail label="Length" value={formatTime(video.durationMs)} />
      <Detail label="Size" value={formatSize(video.sizeBytes)} />
      {video.width > 0 && <Detail label="Resolution" value={`${video.width} × ${video.height}`} />}
      <Detail label="Type" value={video.mimeType} />
      <Detail
        label="Added"
        value={added.toLocaleString(undefined, {dateStyle: 'medium', timeStyle: 'short'})}
      />
    </Dialog>
  );
}

function Detail({label, value}: {label: string; value: string}) {
  const colors = useColors();
  return (
    <View style={styles.detail}>
      <Text style={[type.labelSmall, {color: colors.onSurfaceVariant}]}>{label}</Text>
      <Text style={type.bodyMedium}>{value}</Text>
    </View>
  );
}

const linkPattern = /^(https?|rtsp):\/\/[^\s/]+\S*$/i;

export function LinkDialog({onDismiss, onPlay}: {onDismiss: () => void; onPlay: (url: string) => void}) {
  const [text, setText] = useState('');
  const recent = useSettings(s => s.recentUrls)
    .split('\n')
    .filter(Boolean);
  const url = text.trim();
  const valid = linkPattern.test(url);

  const submit = (value: string) => {
    const others = recent.filter(r => r !== value);
    changeSettings({recentUrls: [value, ...others].slice(0, 8).join('\n')});
    onPlay(value);
  };

  return (
    <Dialog
      title="Play from a link"
      onDismiss={onDismiss}
      actions={
        <>
          <Button kind="text" label="Cancel" onPress={onDismiss} />
          <Button kind="text" label="Play" disabled={!valid} onPress={() => submit(url)} />
        </>
      }>
      <Field
        label="Address"
        placeholder="https://…"
        hint="Video file, HLS, DASH or RTSP address"
        value={text}
        onChange={setText}
        onSubmit={() => valid && submit(url)}
        link
      />
      {recent.map(item => (
        <Touchable
          key={item}
          accessibilityLabel={item}
          onPress={() => submit(item)}
          style={styles.recentLink}>
          <Text numberOfLines={1} style={type.bodyMedium}>
            {item}
          </Text>
        </Touchable>
      ))}
    </Dialog>
  );
}

type FieldProps = {
  label: string;
  value: string;
  onChange: (text: string) => void;
  onSubmit?: () => void;
  placeholder?: string;
  hint?: string;
  link?: boolean;
};

function Field({label, value, onChange, onSubmit, placeholder, hint, link}: FieldProps) {
  const colors = useColors();
  return (
    <>
      <TextInput
        autoFocus
        accessibilityLabel={label}
        value={value}
        onChangeText={onChange}
        onSubmitEditing={onSubmit}
        placeholder={placeholder}
        placeholderTextColor={colors.onSurfaceVariant}
        cursorColor={colors.primary}
        selectionColor={colors.primaryContainer}
        keyboardType={link ? 'url' : 'default'}
        autoCapitalize={link ? 'none' : 'sentences'}
        autoCorrect={!link}
        returnKeyType={link ? 'go' : 'done'}
        style={[type.bodyLarge, styles.field, {color: colors.onSurface, borderColor: colors.primary}]}
      />
      {hint && <Text style={[type.bodySmall, styles.hint, {color: colors.onSurfaceVariant}]}>{hint}</Text>}
    </>
  );
}

const styles = StyleSheet.create({
  heading: {paddingHorizontal: 24, paddingBottom: 8},
  row: {flexDirection: 'row', alignItems: 'center', gap: 20, paddingHorizontal: 24, minHeight: 54},
  choice: {flexDirection: 'row', alignItems: 'center', gap: 20, paddingHorizontal: 24, minHeight: 48},
  divider: {height: 1, marginVertical: 8},
  detail: {paddingBottom: 10},
  field: {borderWidth: 2, borderRadius: 4, paddingHorizontal: 14, height: 56, lineHeight: undefined},
  hint: {paddingHorizontal: 14, paddingTop: 4, paddingBottom: 8},
  recentLink: {paddingVertical: 14},
});
