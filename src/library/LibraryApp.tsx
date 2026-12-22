import React, {useCallback, useDeferredValue, useEffect, useMemo, useState} from 'react';
import {ActivityIndicator, FlatList, RefreshControl, StyleSheet, TextInput, View} from 'react-native';
import {SafeAreaProvider, useSafeAreaInsets} from 'react-native-safe-area-context';
import type {HistoryEntry, Video} from '../native/NativeMatinee';
import Matinee from '../native/NativeMatinee';
import {forget, recentEntries, useHistory} from '../stores/history';
import {
  foldersOf,
  refreshLibrary,
  searchVideos,
  sortVideos,
  useLibrary,
  type Folder,
} from '../stores/library';
import {useCurrentItem, usePlayer} from '../stores/playback';
import {changeSettings, useSettings} from '../stores/settings';
import {Button, Icon, IconButton, Text, Touchable} from '../ui/basics';
import type {IconName} from '../ui/glyphs';
import {useBack} from '../ui/overlays';
import {Themed, type, useColors, useIsDark} from '../ui/theme';
import {useAccess} from './access';
import {FolderItem, LinkItem, VideoItem} from './items';
import {playEntry, playLink, playVideo} from './play';
import {SettingsScreen} from './SettingsScreen';
import {LinkDialog, SortSheet, VideoSheet} from './sheets';

const tabs = {
  folders: {label: 'Folders', icon: 'folder'},
  videos: {label: 'Videos', icon: 'video_library'},
  recent: {label: 'Recent', icon: 'history'},
} as const satisfies Record<string, {label: string; icon: IconName}>;
type Tab = keyof typeof tabs;

export function LibraryApp() {
  const dark = useIsDark();
  useEffect(() => Matinee.setBarStyle(dark), [dark]);
  return (
    <SafeAreaProvider>
      <Themed dark={dark}>
        <Library />
      </Themed>
    </SafeAreaProvider>
  );
}

function Library() {
  const colors = useColors();
  const insets = useSafeAreaInsets();
  const [access, requestAccess] = useAccess();
  const [tab, setTab] = useState<Tab>('folders');
  const [folderId, setFolderId] = useState<string | null>(null);
  /** Null while the search bar is closed. */
  const [query, setQuery] = useState<string | null>(null);
  const [overlay, setOverlay] = useState<'sort' | 'link' | 'settings' | null>(null);
  const [selected, setSelected] = useState<Video | null>(null);

  const {videos, loading} = useLibrary();
  const sortBy = useSettings(s => s.sortBy);
  const descending = useSettings(s => s.sortDescending);
  const sorted = useMemo(() => sortVideos(videos, sortBy, descending), [videos, sortBy, descending]);
  const folders = useMemo(() => foldersOf(sorted), [sorted]);
  const folder = folders.find(f => f.id === folderId);

  const wanted = useDeferredValue(query?.trim() ?? '');
  const found = useMemo(
    // Inside a folder, search stays in that folder.
    () => (wanted ? searchVideos(folder?.videos ?? sorted, wanted) : null),
    [wanted, folder, sorted],
  );

  const closeFolder = useCallback(() => setFolderId(null), []);
  const closeSearch = useCallback(() => setQuery(null), []);
  const closeOverlay = useCallback(() => setOverlay(null), []);
  // The later of the two wins, so search closes before the folder does.
  useBack(closeFolder, folder !== undefined && query === null);
  useBack(closeSearch, query !== null);

  if (overlay === 'settings') {
    return <SettingsScreen onBack={closeOverlay} />;
  }

  const content = () => {
    if (found) {
      return found.length > 0 ? (
        <VideoList videos={found} showFolder={!folder} onMenu={setSelected} />
      ) : (
        <Message
          title="No matches"
          body={`No video name${folder ? ` in ${folder.name}` : ''} contains “${wanted}”.`}
        />
      );
    }
    if (folder) {
      return <VideoList key={folder.id} videos={folder.videos} onMenu={setSelected} />;
    }
    if (tab === 'recent') {
      return <RecentList onMenu={setSelected} />;
    }
    if (access === 'none') {
      return (
        <Message
          title="Let Matinee find your videos"
          body="It needs access to the videos on this phone to list and play them."
          action="Allow access"
          onAction={requestAccess}
        />
      );
    }
    if (loading) {
      return <ActivityIndicator style={styles.fill} size="large" color={colors.primary} />;
    }
    if (videos.length === 0) {
      return (
        <Message
          title="No videos yet"
          body="Videos you record, download or copy to this phone show up here."
        />
      );
    }
    return (
      <>
        {access === 'partial' && <PartialAccessBar onChange={requestAccess} />}
        {tab === 'folders' ? (
          <FolderList folders={folders} onOpen={f => setFolderId(f.id)} />
        ) : (
          <VideoList videos={sorted} showFolder onMenu={setSelected} />
        )}
      </>
    );
  };

  return (
    <View style={[styles.fill, {backgroundColor: colors.surface}]}>
      <View style={{paddingTop: insets.top, paddingLeft: insets.left, paddingRight: insets.right}}>
        {query !== null ? (
          <SearchBar
            query={query}
            hint={folder ? `Search in ${folder.name}` : 'Search videos'}
            onChange={setQuery}
            onClose={closeSearch}
          />
        ) : (
          <TitleBar
            folder={folder}
            onBack={closeFolder}
            onSearch={() => setQuery('')}
            onSort={() => setOverlay('sort')}
            onLink={() => setOverlay('link')}
            onSettings={() => setOverlay('settings')}
          />
        )}
      </View>
      <View style={[styles.fill, {paddingLeft: insets.left, paddingRight: insets.right}]}>
        {content()}
        {query === null && tab !== 'recent' && <ResumeButton bottom={folder ? insets.bottom : 0} />}
      </View>
      <NowPlayingBar bottom={folder ? insets.bottom : 0} />
      {!folder && (
        <View
          accessibilityRole="tablist"
          style={[styles.tabs, {backgroundColor: colors.containerLow, paddingBottom: insets.bottom}]}>
          {(Object.keys(tabs) as Tab[]).map(name => (
            <TabButton
              key={name}
              {...tabs[name]}
              selected={tab === name}
              onPress={() => {
                setTab(name);
                setQuery(null);
              }}
            />
          ))}
        </View>
      )}

      {overlay === 'sort' && <SortSheet onDismiss={closeOverlay} />}
      {overlay === 'link' && (
        <LinkDialog
          onDismiss={closeOverlay}
          onPlay={url => {
            closeOverlay();
            playLink(url);
          }}
        />
      )}
      {selected && <VideoSheet video={selected} onDismiss={() => setSelected(null)} />}
    </View>
  );
}

type TitleBarProps = {
  folder?: Folder;
  onBack: () => void;
  onSearch: () => void;
  onSort: () => void;
  onLink: () => void;
  onSettings: () => void;
};

function TitleBar({folder, onBack, onSearch, onSort, onLink, onSettings}: TitleBarProps) {
  const grid = useSettings(s => s.grid);
  return (
    <View style={styles.bar}>
      {folder && <IconButton icon="arrow_back" label="Back" onPress={onBack} />}
      <Text numberOfLines={1} accessibilityRole="header" style={[type.titleLarge, styles.barTitle]}>
        {folder?.name ?? 'Matinee'}
      </Text>
      <IconButton
        icon="search"
        label={folder ? `Search in ${folder.name}` : 'Search videos'}
        onPress={onSearch}
      />
      <IconButton icon="sort" label="Sort" onPress={onSort} />
      <IconButton
        icon={grid ? 'view_list' : 'grid_view'}
        label={grid ? 'Show as list' : 'Show as grid'}
        onPress={() => changeSettings({grid: !grid})}
      />
      <IconButton icon="link" label="Play from a link" onPress={onLink} />
      <IconButton icon="settings" label="Settings" onPress={onSettings} />
    </View>
  );
}

type SearchBarProps = {query: string; hint: string; onChange: (query: string) => void; onClose: () => void};

function SearchBar({query, hint, onChange, onClose}: SearchBarProps) {
  const colors = useColors();
  return (
    <View style={styles.bar}>
      <IconButton icon="arrow_back" label="Close search" onPress={onClose} />
      <TextInput
        autoFocus
        accessibilityLabel={hint}
        value={query}
        onChangeText={onChange}
        placeholder={hint}
        placeholderTextColor={colors.onSurfaceVariant}
        cursorColor={colors.primary}
        selectionColor={colors.primaryContainer}
        returnKeyType="search"
        style={[styles.searchInput, {color: colors.onSurface}]}
      />
      {query !== '' && <IconButton icon="close" label="Clear" onPress={() => onChange('')} />}
    </View>
  );
}

type TabButtonProps = {label: string; icon: IconName; selected: boolean; onPress: () => void};

function TabButton({label, icon, selected, onPress}: TabButtonProps) {
  const colors = useColors();
  return (
    <Touchable
      borderless
      accessibilityRole="tab"
      accessibilityLabel={label}
      accessibilityState={{selected}}
      onPress={onPress}
      style={styles.tab}>
      <View
        // A new view for each state: changing the background of an old one draws it with square corners.
        key={String(selected)}
        style={[styles.tabPill, selected && {backgroundColor: colors.primaryContainer}]}>
        <Icon name={icon} color={selected ? colors.onPrimaryContainer : colors.onSurfaceVariant} />
      </View>
      <Text style={[type.labelSmall, {color: selected ? colors.onSurface : colors.onSurfaceVariant}]}>
        {label}
      </Text>
    </Touchable>
  );
}

// ---- Lists ----

type GridProps<T> = {
  items: T[];
  grid: boolean;
  keyOf: (item: T) => string;
  render: (item: T) => React.ReactElement;
};

/** As many columns as fit, for phones, tablets and either orientation. */
function Grid<T>({items, grid, keyOf, render}: GridProps<T>) {
  const colors = useColors();
  const [width, setWidth] = useState(0);
  const columns = Math.max(1, Math.floor((width - 16) / (grid ? 160 : 340)));
  const cell = {width: `${100 / columns}%`} as const;
  return (
    <View style={styles.fill} onLayout={e => setWidth(e.nativeEvent.layout.width)}>
      {width > 0 && (
        <FlatList
          // React Native can't change the number of columns in place.
          key={columns}
          data={items}
          numColumns={columns}
          keyExtractor={keyOf}
          renderItem={({item}) => <View style={cell}>{render(item)}</View>}
          contentContainerStyle={styles.list}
          keyboardShouldPersistTaps="handled"
          keyboardDismissMode="on-drag"
          refreshControl={
            <RefreshControl
              refreshing={false}
              onRefresh={refreshLibrary}
              colors={[colors.primary]}
              progressBackgroundColor={colors.containerHigh}
            />
          }
        />
      )}
    </View>
  );
}

function FolderList({folders, onOpen}: {folders: Folder[]; onOpen: (folder: Folder) => void}) {
  const grid = useSettings(s => s.grid);
  return (
    <Grid
      items={folders}
      grid={grid}
      keyOf={f => f.id}
      render={f => <FolderItem folder={f} grid={grid} onOpen={onOpen} />}
    />
  );
}

type VideoListProps = {videos: Video[]; showFolder?: boolean; onMenu: (video: Video) => void};

function VideoList({videos, showFolder = false, onMenu}: VideoListProps) {
  const grid = useSettings(s => s.grid);
  const play = useCallback((video: Video) => playVideo(videos, video), [videos]);
  return (
    <Grid
      items={videos}
      grid={grid}
      keyOf={v => v.uri}
      render={v => <VideoItem video={v} grid={grid} showFolder={showFolder} onPlay={play} onMenu={onMenu} />}
    />
  );
}

function RecentList({onMenu}: {onMenu: (video: Video) => void}) {
  const history = useHistory();
  const videos = useLibrary(s => s.videos);
  const recent = useMemo(() => recentEntries(history), [history]);
  const byUri = useMemo(() => new Map(videos.map(v => [v.uri, v])), [videos]);
  if (recent.length === 0) {
    return (
      <Message
        title="Nothing watched yet"
        body="Videos you play are kept here so you can pick up where you left off."
      />
    );
  }
  const render = (entry: HistoryEntry) => {
    const video = byUri.get(entry.uri);
    return video ? (
      <VideoItem video={video} grid={false} showFolder onPlay={() => playEntry(entry)} onMenu={onMenu} />
    ) : (
      <LinkItem entry={entry} onPlay={playEntry} onRemove={forget} />
    );
  };
  return <Grid items={recent} grid={false} keyOf={e => e.uri} render={render} />;
}

// ---- Around the lists ----

function PartialAccessBar({onChange}: {onChange: () => void}) {
  const colors = useColors();
  return (
    <View style={[styles.partial, {backgroundColor: colors.container}]}>
      <Text style={[type.bodyMedium, styles.fill]}>Showing only the videos you picked.</Text>
      <Button kind="text" label="Change" onPress={onChange} />
    </View>
  );
}

type MessageProps = {title: string; body: string; action?: string; onAction?: () => void};

function Message({title, body, action, onAction}: MessageProps) {
  const colors = useColors();
  return (
    <View style={styles.message}>
      <Text style={[type.titleLarge, styles.centered]}>{title}</Text>
      <Text style={[styles.messageBody, {color: colors.onSurfaceVariant}]}>{body}</Text>
      {action && onAction && <Button label={action} onPress={onAction} />}
    </View>
  );
}

/** Picks up the last unfinished video. */
function ResumeButton({bottom}: {bottom: number}) {
  const colors = useColors();
  const current = useCurrentItem();
  const history = useHistory();
  const last = useMemo(() => recentEntries(history).find(e => !e.finished && e.positionMs > 0), [history]);
  if (!last || current) {
    return null;
  }
  return (
    <View style={[styles.resume, {bottom: bottom + 16, backgroundColor: colors.primary}]}>
      <Touchable
        accessibilityLabel={`Resume ${last.title}`}
        onPress={() => playEntry(last)}
        style={styles.resumeInside}>
        <Icon name="play_arrow" color={colors.onPrimary} />
        <Text numberOfLines={1} style={[type.label, styles.shrink, {color: colors.onPrimary}]}>
          {last.title}
        </Text>
      </Touchable>
    </View>
  );
}

/** Shown while something is still playing in the background or in a floating window. */
function NowPlayingBar({bottom}: {bottom: number}) {
  const colors = useColors();
  const item = useCurrentItem();
  const isPlaying = usePlayer(s => s.isPlaying);
  if (!item) {
    return null;
  }
  return (
    <View style={{backgroundColor: colors.containerHigh, paddingBottom: bottom}}>
      <Touchable
        accessibilityLabel={`Open ${item.title}`}
        onPress={() => Matinee.reopenPlayer()}
        style={styles.nowPlaying}>
        <Text numberOfLines={1} style={[type.titleSmall, styles.fill]}>
          {item.title}
        </Text>
        <IconButton
          icon={isPlaying ? 'pause' : 'play_arrow'}
          label={isPlaying ? 'Pause' : 'Play'}
          onPress={() => Matinee.togglePlay()}
        />
        <IconButton icon="close" label="Stop" onPress={() => Matinee.shutdown()} />
      </Touchable>
    </View>
  );
}

const styles = StyleSheet.create({
  fill: {flex: 1},
  shrink: {flexShrink: 1},
  centered: {textAlign: 'center'},
  bar: {height: 64, flexDirection: 'row', alignItems: 'center', paddingHorizontal: 4},
  barTitle: {flex: 1, paddingHorizontal: 12},
  searchInput: {flex: 1, height: 56, fontSize: 16, paddingHorizontal: 8},
  tabs: {flexDirection: 'row'},
  tab: {flex: 1, height: 80, alignItems: 'center', justifyContent: 'center', gap: 4},
  tabPill: {width: 64, height: 32, borderRadius: 16, alignItems: 'center', justifyContent: 'center'},
  list: {paddingHorizontal: 8, paddingTop: 4, paddingBottom: 96},
  partial: {flexDirection: 'row', alignItems: 'center', paddingLeft: 16, paddingRight: 4},
  message: {flex: 1, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 40},
  messageBody: {textAlign: 'center', maxWidth: 320, marginTop: 8, marginBottom: 24},
  resume: {position: 'absolute', right: 16, borderRadius: 16, overflow: 'hidden', elevation: 6},
  resumeInside: {
    height: 56,
    maxWidth: 240,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingHorizontal: 18,
  },
  nowPlaying: {height: 60, flexDirection: 'row', alignItems: 'center', paddingLeft: 16, paddingRight: 4},
});
