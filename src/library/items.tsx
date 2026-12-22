import React, {memo} from 'react';
import {Image, StyleSheet, View} from 'react-native';
import {formatSize, formatTime, plural} from '../lib/format';
import type {HistoryEntry, Video} from '../native/NativeMatinee';
import {useHistory, watchedFraction} from '../stores/history';
import {isNew, titleOf, type Folder} from '../stores/library';
import {Icon, IconButton, Text, Touchable} from '../ui/basics';
import {type, useColors} from '../ui/theme';
import {useThumbnail} from './thumbnails';

type FolderItemProps = {folder: Folder; grid: boolean; onOpen: (folder: Folder) => void};

export const FolderItem = memo(({folder, grid, onOpen}: FolderItemProps) => {
  const {videos} = folder;
  const newCount = useHistory(history => videos.filter(v => isNew(v, history[v.uri])).length);
  return (
    <ItemLayout
      grid={grid}
      stacked
      title={folder.name}
      detail={`${plural(videos.length, 'video')} · ${formatSize(folder.sizeBytes)}`}
      onPress={() => onOpen(folder)}
      artwork={
        <>
          <Artwork video={videos.find(v => v.durationMs > 0) ?? videos[0]} />
          {newCount > 0 && <Badge text={`${newCount} new`} accent />}
          <Badge text={String(videos.length)} />
        </>
      }
    />
  );
});

function qualityOf({width, height}: Video): string | null {
  const lines = Math.min(width, height);
  if (lines >= 2160) {
    return '4K';
  }
  const step = [1440, 1080, 720].find(n => lines >= n);
  return lines > 0 ? `${step ?? lines}p` : null;
}

function watchState(entry?: HistoryEntry): string | null {
  if (!entry?.playedAt) {
    return null;
  }
  if (entry.finished) {
    return 'Watched';
  }
  return entry.positionMs > 0 ? `${formatTime(entry.durationMs - entry.positionMs)} left` : null;
}

type VideoItemProps = {
  video: Video;
  grid: boolean;
  showFolder: boolean;
  onPlay: (video: Video) => void;
  onMenu: (video: Video) => void;
};

export const VideoItem = memo(({video, grid, showFolder, onPlay, onMenu}: VideoItemProps) => {
  const colors = useColors();
  const history = useHistory(s => s[video.uri]);
  const title = titleOf(video);
  // Android can't read the length of every format; after one viewing the player knows it.
  const length = video.durationMs || history?.durationMs || 0;
  const detail = [
    watchState(history),
    showFolder && video.folderName,
    qualityOf(video),
    formatSize(video.sizeBytes),
  ];
  return (
    <ItemLayout
      grid={grid}
      title={title}
      detail={detail.filter(Boolean).join(' · ')}
      onPress={() => onPlay(video)}
      onLongPress={() => onMenu(video)}
      artwork={
        <>
          <Artwork video={video} dim={history?.finished} />
          {isNew(video, history) && <Badge text="New" accent />}
          {length > 0 && <Badge text={formatTime(length)} />}
          <ProgressLine entry={history} />
        </>
      }
      trailing={
        <IconButton
          icon="more_vert"
          label={`Options for ${title}`}
          color={colors.onSurfaceVariant}
          onPress={() => onMenu(video)}
        />
      }
    />
  );
});

type LinkItemProps = {
  entry: HistoryEntry;
  onPlay: (entry: HistoryEntry) => void;
  onRemove: (uri: string) => void;
};

/** Something watched that isn't in the library, such as a link. */
export const LinkItem = memo(({entry, onPlay, onRemove}: LinkItemProps) => {
  const colors = useColors();
  return (
    <ItemLayout
      grid={false}
      title={entry.title}
      detail={entry.uri}
      onPress={() => onPlay(entry)}
      artwork={
        <>
          <View style={[styles.picture, {backgroundColor: colors.containerHigh}]}>
            <Icon name="link" color={colors.onSurfaceVariant} />
          </View>
          <ProgressLine entry={entry} />
        </>
      }
      trailing={
        <IconButton
          icon="close"
          label="Remove from recent"
          color={colors.onSurfaceVariant}
          onPress={() => onRemove(entry.uri)}
        />
      }
    />
  );
});

type ItemLayoutProps = {
  grid: boolean;
  title: string;
  detail: string;
  artwork: React.ReactNode;
  trailing?: React.ReactNode;
  /** Drawn like a pile, for folders. */
  stacked?: boolean;
  onPress: () => void;
  onLongPress?: () => void;
};

function ItemLayout({
  grid,
  title,
  detail,
  artwork,
  trailing,
  stacked,
  onPress,
  onLongPress,
}: ItemLayoutProps) {
  const colors = useColors();
  return (
    <View style={styles.item}>
      <Touchable
        accessibilityLabel={`${title}, ${detail}`}
        onPress={onPress}
        onLongPress={onLongPress}
        style={grid ? styles.gridItem : styles.listItem}>
        <View style={grid ? undefined : styles.listCover}>
          {stacked && <View style={[styles.pile, {backgroundColor: colors.outlineVariant}]} />}
          <View style={styles.cover}>{artwork}</View>
        </View>
        <View style={grid ? styles.gridText : styles.listText}>
          <Text numberOfLines={grid ? 1 : 2} style={type.titleSmall}>
            {title}
          </Text>
          <Text numberOfLines={1} style={[type.bodySmall, {color: colors.onSurfaceVariant}]}>
            {detail}
          </Text>
        </View>
        {!grid && trailing}
      </Touchable>
    </View>
  );
}

function Artwork({video, dim}: {video: Video; dim?: boolean}) {
  const colors = useColors();
  const path = useThumbnail(video);
  return (
    <View style={[styles.picture, {backgroundColor: colors.containerHigh}]}>
      {path ? (
        <Image source={{uri: path}} fadeDuration={0} style={[StyleSheet.absoluteFill, dim && styles.dim]} />
      ) : (
        <Icon name="movie" color={colors.outline} />
      )}
    </View>
  );
}

function Badge({text, accent}: {text: string; accent?: boolean}) {
  const colors = useColors();
  return (
    <View
      style={[
        styles.badge,
        accent ? [styles.newBadge, {backgroundColor: colors.primary}] : styles.lengthBadge,
      ]}>
      <Text style={[styles.badgeText, {color: accent ? colors.onPrimary : 'white'}]}>{text}</Text>
    </View>
  );
}

function ProgressLine({entry}: {entry?: HistoryEntry}) {
  const colors = useColors();
  const fraction = watchedFraction(entry);
  if (fraction <= 0) {
    return null;
  }
  return (
    <View style={styles.progress}>
      <View style={[styles.progressDone, {width: `${fraction * 100}%`, backgroundColor: colors.primary}]} />
    </View>
  );
}

const styles = StyleSheet.create({
  item: {flex: 1, borderRadius: 12, overflow: 'hidden'},
  gridItem: {padding: 8},
  gridText: {paddingTop: 8, gap: 2},
  listItem: {flexDirection: 'row', alignItems: 'center', paddingVertical: 8, paddingLeft: 8, minHeight: 92},
  listCover: {width: 136},
  listText: {flex: 1, paddingLeft: 14, paddingRight: 4, gap: 2},
  pile: {
    alignSelf: 'center',
    width: '86%',
    height: 4,
    borderTopLeftRadius: 4,
    borderTopRightRadius: 4,
  },
  cover: {aspectRatio: 16 / 9, borderRadius: 8, overflow: 'hidden'},
  picture: {...StyleSheet.absoluteFill, alignItems: 'center', justifyContent: 'center'},
  dim: {opacity: 0.5},
  badge: {position: 'absolute', borderRadius: 4, paddingHorizontal: 5, paddingVertical: 1},
  newBadge: {top: 6, left: 6},
  lengthBadge: {bottom: 6, right: 6, backgroundColor: 'rgba(0,0,0,0.72)'},
  badgeText: {fontSize: 11, lineHeight: 15},
  progress: {
    position: 'absolute',
    left: 0,
    right: 0,
    bottom: 0,
    height: 3,
    backgroundColor: 'rgba(0,0,0,0.5)',
  },
  progressDone: {height: 3},
});
