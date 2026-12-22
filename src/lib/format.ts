/** 75_000 -> "1:15", 3_675_000 -> "1:01:15". */
export function formatTime(ms: number): string {
  const total = Math.floor(Math.abs(ms) / 1000);
  const h = Math.floor(total / 3600);
  const m = Math.floor(total / 60) % 60;
  const pad = (n: number) => String(n).padStart(2, '0');
  const sign = ms <= -1000 ? '-' : '';
  return sign + (h > 0 ? `${h}:${pad(m)}` : `${m}`) + `:${pad(total % 60)}`;
}

export function formatSize(bytes: number): string {
  if (bytes >= 2 ** 30) {
    return `${(bytes / 2 ** 30).toFixed(2)} GB`;
  }
  return bytes >= 2 ** 20 ? `${(bytes / 2 ** 20).toFixed(0)} MB` : `${(bytes / 1024).toFixed(0)} KB`;
}

export const formatSpeed = (speed: number) => `${Number(speed.toFixed(2))}×`;

export const plural = (n: number, one: string) => (n === 1 ? `1 ${one}` : `${n} ${one}s`);

export const clamp = (value: number, min: number, max: number) => Math.min(Math.max(value, min), max);

/** "Film.2020.mkv" -> "Film.2020" */
export function withoutExtension(name: string): string {
  const dot = name.lastIndexOf('.');
  return dot < 0 ? name : name.slice(0, dot);
}
