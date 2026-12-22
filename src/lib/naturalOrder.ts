const isDigit = (c: string) => c >= '0' && c <= '9';

/** Compares names the way people number episodes: "Episode 2" sorts before "Episode 10". */
export function naturalOrder(a: string, b: string): number {
  let i = 0;
  let j = 0;
  while (i < a.length && j < b.length) {
    if (isDigit(a[i]) && isDigit(b[j])) {
      const startA = i;
      const startB = j;
      while (i < a.length && isDigit(a[i])) {
        i++;
      }
      while (j < b.length && isDigit(b[j])) {
        j++;
      }
      // Compared as text, so numbers of any length work.
      const na = a.slice(startA, i).replace(/^0+/, '');
      const nb = b.slice(startB, j).replace(/^0+/, '');
      if (na !== nb) {
        return na.length !== nb.length ? na.length - nb.length : na < nb ? -1 : 1;
      }
    } else {
      const ca = a[i].toLowerCase();
      const cb = b[j].toLowerCase();
      if (ca !== cb) {
        return ca < cb ? -1 : 1;
      }
      i++;
      j++;
    }
  }
  return a.length - i - (b.length - j);
}
