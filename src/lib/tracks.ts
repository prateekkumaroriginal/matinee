import type {Track} from '../native/NativeMatinee';

const codecs: Record<string, string> = {
  'video/avc': 'H.264',
  'video/hevc': 'HEVC',
  'video/dolby-vision': 'Dolby Vision',
  'video/av01': 'AV1',
  'video/x-vnd.on2.vp9': 'VP9',
  'video/x-vnd.on2.vp8': 'VP8',
  'video/mp4v-es': 'MPEG-4',
  'video/mpeg2': 'MPEG-2',
  'video/3gpp': 'H.263',
  'audio/mp4a-latm': 'AAC',
  'audio/ac3': 'Dolby Digital',
  'audio/eac3': 'Dolby Digital Plus',
  'audio/eac3-joc': 'Dolby Digital Plus',
  'audio/true-hd': 'Dolby TrueHD',
  'audio/vnd.dts': 'DTS',
  'audio/vnd.dts.hd': 'DTS-HD',
  'audio/vnd.dts.hd;profile=lbr': 'DTS-HD',
  'audio/mpeg': 'MP3',
  'audio/opus': 'Opus',
  'audio/vorbis': 'Vorbis',
  'audio/flac': 'FLAC',
  'audio/alac': 'ALAC',
};

export function codecName(mime?: string): string {
  if (!mime) {
    return 'unknown format';
  }
  return (
    codecs[mime] ??
    mime
      .slice(mime.indexOf('/') + 1)
      .replace(/^x-/, '')
      .toUpperCase()
  );
}

/** "English" / "Commentary (English)" / "Track 2". */
export function trackTitle({language, label}: Track, index: number): string {
  if (label && language && !label.toLowerCase().includes(language.toLowerCase())) {
    return `${label} (${language})`;
  }
  return label || language || `Track ${index + 1}`;
}

const layouts: Record<number, string | undefined> = {
  1: 'mono',
  2: 'stereo',
  6: '5.1',
  8: '7.1',
};

export function audioDetail(track: Track): string {
  const {channels, sampleRate} = track;
  return [
    codecName(track.mime),
    channels > 0 && (layouts[channels] ?? `${channels} channels`),
    sampleRate > 0 && `${Math.floor(sampleRate / 1000)} kHz`,
  ]
    .filter(Boolean)
    .join(' · ');
}

export function videoDetail(track: Track): string {
  return [
    codecName(track.mime),
    `${track.width} × ${track.height}`,
    track.frameRate > 0 && `${track.frameRate.toFixed(2)} fps`,
    track.bitrate > 0 && `${(track.bitrate / 1e6).toFixed(1)} Mbps`,
  ]
    .filter(Boolean)
    .join(' · ');
}
