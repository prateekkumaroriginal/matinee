import React from 'react';
import {
  Pressable,
  StyleSheet,
  Text as NativeText,
  View,
  type PressableProps,
  type StyleProp,
  type TextProps,
  type ViewStyle,
} from 'react-native';
import {glyphs, type IconName} from './glyphs';
import {type, useColors} from './theme';

export function Text({style, ...props}: TextProps) {
  const colors = useColors();
  return <NativeText {...props} style={[type.bodyLarge, {color: colors.onSurface}, style]} />;
}

export function Icon({name, size = 24, color}: {name: IconName; size?: number; color?: string}) {
  const colors = useColors();
  return (
    <NativeText
      allowFontScaling={false}
      accessible={false}
      importantForAccessibility="no"
      style={[
        styles.icon,
        {fontSize: size, lineHeight: size, width: size, color: color ?? colors.onSurface},
      ]}>
      {String.fromCodePoint(glyphs[name])}
    </NativeText>
  );
}

type TouchableProps = Omit<PressableProps, 'style'> & {
  style?: StyleProp<ViewStyle>;
  /** Ripple past the edges, for round buttons. */
  borderless?: boolean;
};

/** Anything that can be tapped, with Android's ripple. */
export function Touchable({style, borderless, ...props}: TouchableProps) {
  const colors = useColors();
  return (
    <Pressable
      accessibilityRole="button"
      android_ripple={{color: colors.ripple, borderless, foreground: !borderless}}
      {...props}
      style={style}
    />
  );
}

type IconButtonProps = {
  icon: IconName;
  label: string;
  onPress: () => void;
  color?: string;
  size?: number;
  disabled?: boolean;
};

export function IconButton({icon, label, onPress, color, size, disabled}: IconButtonProps) {
  return (
    <Touchable
      borderless
      accessibilityLabel={label}
      disabled={disabled}
      onPress={onPress}
      style={[styles.iconButton, disabled && styles.disabled]}>
      <Icon name={icon} size={size} color={color} />
    </Touchable>
  );
}

type ButtonProps = {
  label: string;
  onPress: () => void;
  kind?: 'filled' | 'outlined' | 'text';
  icon?: IconName;
  disabled?: boolean;
};

export function Button({label, onPress, kind = 'filled', icon, disabled}: ButtonProps) {
  const colors = useColors();
  const color = kind === 'filled' ? colors.onPrimary : colors.primary;
  return (
    <View
      style={[
        styles.button,
        kind === 'filled' && {backgroundColor: colors.primary},
        kind === 'outlined' && {borderWidth: 1, borderColor: colors.outline},
        disabled && styles.disabled,
      ]}>
      <Touchable
        accessibilityLabel={label}
        disabled={disabled}
        onPress={onPress}
        style={[styles.buttonInside, kind === 'text' && styles.textButton]}>
        {icon && <Icon name={icon} size={20} color={color} />}
        <Text numberOfLines={1} style={[type.label, {color}]}>
          {label}
        </Text>
      </Touchable>
    </View>
  );
}

export function Chip({label, selected, onPress}: {label: string; selected: boolean; onPress: () => void}) {
  const colors = useColors();
  return (
    <View
      style={[
        styles.chip,
        selected
          ? {borderColor: colors.primaryContainer, backgroundColor: colors.primaryContainer}
          : {borderColor: colors.outline, backgroundColor: 'transparent'},
      ]}>
      <Touchable
        accessibilityLabel={label}
        accessibilityState={{selected}}
        onPress={onPress}
        hitSlop={{top: 8, bottom: 8}}
        style={styles.chipInside}>
        <Text style={[type.label, {color: selected ? colors.onPrimaryContainer : colors.onSurfaceVariant}]}>
          {label}
        </Text>
      </Touchable>
    </View>
  );
}

const styles = StyleSheet.create({
  icon: {
    fontFamily: 'MaterialIconsRound-Regular',
    textAlign: 'center',
    includeFontPadding: false,
  },
  iconButton: {width: 48, height: 48, alignItems: 'center', justifyContent: 'center'},
  disabled: {opacity: 0.38},
  button: {borderRadius: 24, overflow: 'hidden'},
  buttonInside: {
    minHeight: 44,
    paddingHorizontal: 22,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 8,
  },
  textButton: {paddingHorizontal: 12},
  chip: {borderRadius: 8, borderWidth: 1, overflow: 'hidden'},
  chipInside: {height: 34, paddingHorizontal: 14, justifyContent: 'center'},
});
