import {useEffect, useState} from 'react';
import type {Video} from '../native/NativeMatinee';
import Matinee from '../native/NativeMatinee';

const known = new Map<string, string>();

/** The path of a still from the video, once there is one. */
export function useThumbnail({uri, sizeBytes, addedAtSec}: Video): string | undefined {
  const version = `${sizeBytes}-${addedAtSec}`;
  const key = `${uri}|${version}`;
  const [, redraw] = useState(0);
  useEffect(() => {
    if (known.has(key)) {
      return;
    }
    let wanted = true;
    Matinee.getThumbnail(uri, version).then(path => {
      known.set(key, path);
      if (wanted) {
        redraw(n => n + 1);
      }
    });
    return () => {
      wanted = false;
    };
  }, [key, uri, version]);
  return known.get(key) || undefined;
}
