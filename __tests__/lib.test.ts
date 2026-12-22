import {accentNames, colorsFor, contrast} from '../src/lib/colors';
import {formatSize, formatSpeed, formatTime, withoutExtension} from '../src/lib/format';
import {naturalOrder} from '../src/lib/naturalOrder';
import {audioDetail, codecName, trackTitle} from '../src/lib/tracks';
import type {Track} from '../src/native/NativeMatinee';

test('times', () => {
  expect(formatTime(0)).toBe('0:00');
  expect(formatTime(75_000)).toBe('1:15');
  expect(formatTime(3_675_000)).toBe('1:01:15');
  expect(formatTime(-500)).toBe('0:00');
  expect(formatTime(-61_000)).toBe('-1:01');
});

test('speeds', () => {
  expect([1, 1.25, 0.5, 2.0000001].map(formatSpeed)).toEqual(['1×', '1.25×', '0.5×', '2×']);
});

test('sizes', () => {
  expect(formatSize(1.5 * 2 ** 30)).toBe('1.50 GB');
  expect(formatSize(20 * 2 ** 20)).toBe('20 MB');
  expect(formatSize(2048)).toBe('2 KB');
});

test('only the extension is dropped from a name', () => {
  expect(withoutExtension('Film.2020.mkv')).toBe('Film.2020');
  expect(withoutExtension('Film')).toBe('Film');
});

test('episodes sort by number', () => {
  const names = ['Show 10.mkv', 'Show 2.mkv', 'show 1.mkv', 'Show 02b.mkv'];
  expect(names.sort(naturalOrder)).toEqual(['show 1.mkv', 'Show 2.mkv', 'Show 02b.mkv', 'Show 10.mkv']);
});

test('natural order survives huge numbers', () => {
  const a = 'clip 99999999999999999999999';
  expect(naturalOrder(a, `${a}0`)).toBeLessThan(0);
  expect(naturalOrder(a, a)).toBe(0);
});

const track = (values: Partial<Track>): Track => ({
  index: 0,
  type: 'audio',
  selected: false,
  supported: true,
  channels: 0,
  sampleRate: 0,
  width: 0,
  height: 0,
  frameRate: 0,
  bitrate: 0,
  ...values,
});

test('track names', () => {
  expect(trackTitle(track({}), 1)).toBe('Track 2');
  expect(trackTitle(track({language: 'English'}), 0)).toBe('English');
  expect(trackTitle(track({language: 'English', label: 'Commentary'}), 0)).toBe('Commentary (English)');
  expect(trackTitle(track({language: 'English', label: 'english 5.1'}), 0)).toBe('english 5.1');
  expect(audioDetail(track({mime: 'audio/ac3', channels: 6, sampleRate: 48_000}))).toBe(
    'Dolby Digital · 5.1 · 48 kHz',
  );
  expect(codecName('video/x-something')).toBe('SOMETHING');
});

describe.each(accentNames)('%s is readable', accent => {
  test.each([true, false])('dark: %s', dark => {
    const c = colorsFor(accent, dark);
    expect(contrast(c.primary, c.onPrimary)).toBeGreaterThanOrEqual(4.5); // buttons
    expect(contrast(c.primary, c.surface)).toBeGreaterThanOrEqual(4.5); // on the page
    expect(contrast(c.primary, c.container)).toBeGreaterThanOrEqual(4.5); // on panels
    expect(contrast(c.primary, c.containerHigh)).toBeGreaterThanOrEqual(dark ? 4.5 : 4); // in dialogs
    expect(contrast(c.primaryContainer, c.onPrimaryContainer)).toBeGreaterThanOrEqual(4.5); // selected tab
  });
});
