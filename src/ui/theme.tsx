import React, {createContext, useContext, useMemo} from 'react';
import {StyleSheet, useColorScheme} from 'react-native';
import {colorsFor, type Colors} from '../lib/colors';
import {useSettings} from '../stores/settings';

const ThemeContext = createContext<Colors>(colorsFor('Vermilion', true));

export const useColors = () => useContext(ThemeContext);

export function useIsDark(): boolean {
  const theme = useSettings(s => s.theme);
  const system = useColorScheme();
  return theme === 'System' ? system === 'dark' : theme === 'Dark';
}

export function Themed({dark, children}: {dark: boolean; children: React.ReactNode}) {
  const accent = useSettings(s => s.accent);
  const colors = useMemo(() => colorsFor(accent, dark), [accent, dark]);
  return <ThemeContext.Provider value={colors}>{children}</ThemeContext.Provider>;
}

export const type = StyleSheet.create({
  headline: {fontSize: 24, lineHeight: 32, fontWeight: '700'},
  titleLarge: {fontSize: 22, lineHeight: 28, fontWeight: '700'},
  titleMedium: {fontSize: 16, lineHeight: 24, fontWeight: '600'},
  titleSmall: {fontSize: 14, lineHeight: 20, fontWeight: '500'},
  bodyLarge: {fontSize: 16, lineHeight: 24},
  bodyMedium: {fontSize: 14, lineHeight: 20},
  bodySmall: {fontSize: 12, lineHeight: 16},
  label: {fontSize: 14, lineHeight: 20, fontWeight: '500'},
  labelSmall: {fontSize: 12, lineHeight: 16, fontWeight: '500'},
});

/** Fixed-width digits, so times don't jitter as they count. */
export const numbers = (size: number) =>
  ({
    fontSize: size,
    fontWeight: '600',
    fontVariant: ['tabular-nums'],
  } as const);
