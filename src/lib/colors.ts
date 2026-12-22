/** Accent colours, each with a light tone for dark screens and a deep tone for light ones. */
export const accents = {
  Vermilion: {onDark: '#FF6A45', onLight: '#C03512'},
  Amber: {onDark: '#FFB938', onLight: '#875800'},
  Green: {onDark: '#5FD38A', onLight: '#1B753C'},
  Teal: {onDark: '#3FD0C9', onLight: '#00706B'},
  Blue: {onDark: '#6FB1FF', onLight: '#1F5FC4'},
  Violet: {onDark: '#B69CFF', onLight: '#6B47C7'},
  Pink: {onDark: '#FF86B3', onLight: '#B52A66'},
  Silver: {onDark: '#D0D5DC', onLight: '#4A525D'},
};
export type Accent = keyof typeof accents;
export const accentNames = Object.keys(accents) as Accent[];

const dark = {
  surface: '#0F1114',
  onSurface: '#ECEEF1',
  onSurfaceVariant: '#9CA3AE',
  containerLow: '#15181C',
  container: '#191C21',
  containerHigh: '#20242A',
  containerHighest: '#292E35',
  outline: '#59606B',
  outlineVariant: '#2A2F37',
  ripple: 'rgba(255,255,255,0.14)',
};

const light: typeof dark = {
  surface: '#F7F8F9',
  onSurface: '#16191D',
  onSurfaceVariant: '#5B636E',
  containerLow: '#F1F3F4',
  container: '#ECEEF0',
  containerHigh: '#E5E8EB',
  containerHighest: '#DDE1E5',
  outline: '#89919C',
  outlineVariant: '#D5DADF',
  ripple: 'rgba(0,0,0,0.10)',
};

const channels = (hex: string) => [1, 3, 5].map(at => parseInt(hex.slice(at, at + 2), 16));

function mix(from: string, to: string, amount: number): string {
  const target = channels(to);
  const mixed = channels(from).map((c, i) =>
    Math.round(c + (target[i] - c) * amount)
      .toString(16)
      .padStart(2, '0'),
  );
  return `#${mixed.join('')}`;
}

/** Tints a neutral scheme with an accent. Everything coloured in the app comes from these few roles. */
export function colorsFor(accent: Accent, isDark: boolean) {
  const base = isDark ? dark : light;
  const primary = accents[accent][isDark ? 'onDark' : 'onLight'];
  return {
    ...base,
    primary,
    onPrimary: isDark ? mix(primary, '#000000', 0.86) : '#FFFFFF',
    primaryContainer: mix(base.surface, primary, isDark ? 0.24 : 0.18),
    onPrimaryContainer: isDark ? mix(primary, '#FFFFFF', 0.7) : mix(primary, '#000000', 0.5),
  };
}
export type Colors = ReturnType<typeof colorsFor>;

function luminance(hex: string): number {
  const [r, g, b] = channels(hex).map(c => {
    const s = c / 255;
    return s <= 0.04045 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

/** WCAG contrast ratio, 1 to 21. */
export function contrast(a: string, b: string): number {
  const [lo, hi] = [luminance(a), luminance(b)].sort((x, y) => x - y);
  return (hi + 0.05) / (lo + 0.05);
}
