import {formatTime} from '../lib/format';
import {codecName} from '../lib/tracks';
import type {Notice, PlayerError} from '../native/NativeMatinee';
import Matinee from '../native/NativeMatinee';

type Message = {text: string; action?: {label: string; run: () => void}};

export function describeNotice({type, startMs, endMs, text}: Notice): Message | null {
  switch (type) {
    case 'resumed':
      return {
        text: `Resumed at ${formatTime(startMs)}`,
        action: {label: 'Start over', run: () => Matinee.seekTo(0)},
      };
    case 'loopStart':
      return {text: `Loop starts at ${formatTime(startMs)}. Tap again to set the end.`};
    case 'loop':
      return {text: `Looping ${formatTime(startMs)} to ${formatTime(endMs)}`};
    case 'loopOff':
      return {text: 'Section loop off'};
    case 'subtitleAdded':
      return {text: `Added ${text}`};
    case 'subtitleUnreadable':
      return {text: "Can't read that file. Use .srt, .vtt, .ass, .ssa or .ttml subtitles."};
    case 'noPicture':
      return {text: `This phone can't decode the picture (${codecName(text)}).`};
    case 'noSound':
      return {text: `This phone can't decode the sound (${codecName(text)}).`};
    default:
      return null;
  }
}

/** Media3 numbers its errors by kind; these are the ones people can do something about. */
export function describeError({code, name}: PlayerError, softwareDecoder: boolean) {
  const decoder = code >= 4000 && code < 5000;
  const [title, body] = (() => {
    switch (code) {
      case 2005:
        return ['This video is gone', 'The file was moved or deleted.'];
      case 2006:
        return ['No access to this video', 'Open it again from the library or your file manager.'];
      case 2001:
      case 2002:
        return ["Can't reach the server", 'Check your connection and the address, then try again.'];
      case 2004:
        return ['The server refused the video', 'The link may have expired or need a sign-in.'];
      case 3001:
      case 3003:
        return ["Can't open this file", "It's damaged or in a format Matinee doesn't support."];
      case 4001:
      case 4003:
      case 4004:
      case 4005:
        return [
          'The decoder gave up',
          `The ${softwareDecoder ? 'hardware' : 'software'} decoder may handle this video.`,
        ];
      default:
        return [
          'Playback stopped',
          name
            .replace(/^ERROR_CODE_/, '')
            .toLowerCase()
            .replace(/_/g, ' '),
        ];
    }
  })();
  return {title, body, decoder};
}
