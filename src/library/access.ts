import {useCallback, useEffect, useRef, useState} from 'react';
import {AppState, Linking, PermissionsAndroid, Platform, type Permission} from 'react-native';
import {refreshLibrary} from '../stores/library';

export type Access = 'none' | 'partial' | 'full';

const {READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED, READ_EXTERNAL_STORAGE} =
  PermissionsAndroid.PERMISSIONS;
const sdk = Number(Platform.Version);
/** Everything first, then, where Android offers it, only the videos the person picks. */
const permissions: Permission[] =
  sdk >= 34
    ? [READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED]
    : [sdk >= 33 ? READ_MEDIA_VIDEO : READ_EXTERNAL_STORAGE];

async function readAccess(): Promise<Access> {
  const [all, some] = await Promise.all(permissions.map(p => PermissionsAndroid.check(p)));
  return all ? 'full' : some ? 'partial' : 'none';
}

/** Null until the first check has finished. */
export function useAccess(): [Access | null, () => Promise<void>] {
  const [access, setAccess] = useState<Access | null>(null);
  const asked = useRef(false);

  const update = useCallback(async () => {
    const now = await readAccess();
    setAccess(now);
    if (now !== 'none') {
      refreshLibrary();
    }
    return now;
  }, []);

  useEffect(() => {
    update();
    // It can be changed in the phone's settings while the app is away.
    const subscription = AppState.addEventListener('change', state => state === 'active' && update());
    return () => subscription.remove();
  }, [update]);

  const request = useCallback(async () => {
    const answers = await PermissionsAndroid.requestMultiple(permissions);
    const blocked = answers[permissions[0]] === PermissionsAndroid.RESULTS.NEVER_ASK_AGAIN;
    // Android stops showing the dialog after repeated refusals; the only way left is the settings page.
    if ((await update()) === 'none' && blocked && asked.current) {
      Linking.openSettings();
    }
    asked.current = true;
  }, [update]);

  return [access, request];
}
