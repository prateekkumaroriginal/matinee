import {clamp} from '../lib/format';

export type Zone = 'left' | 'center' | 'right';
export type Drag = 'seek' | 'brightness' | 'volume' | 'hold' | 'zoom';

export interface GestureHandler {
  doubleTapEnabled(): boolean;
  /** Return false when a gesture is switched off; the touch is then ignored until the finger lifts. */
  onStart(drag: Drag): boolean;
  /** How much of the screen was covered since the drag began: right and up are positive. */
  onDrag(drag: Drag, fraction: number): void;
  onZoom(scale: number, panX: number, panY: number): void;
  onEnd(drag: Drag): void;
  onTap(): void;
  onDoubleTap(zone: Zone): void;
}

export type Touch = {id: string | number; x: number; y: number};

/** Android's own values, so gestures feel the same as in other apps. */
const SLOP = 8;
const HOLD_MS = 400;
const DOUBLE_TAP_MS = 300;
/** Keep tapping within this long to keep skipping. */
const KEEP_SKIPPING_MS = 600;
/** Swipes that start at the very top or bottom belong to the system bars. */
const SYSTEM_EDGE = 28;

type State =
  | {name: 'idle'}
  /** A finger is down and could still become anything. */
  | {name: 'undecided'; down: Touch}
  | {name: 'dragging'; drag: Drag; origin: Touch}
  /** Nothing more happens until every finger is lifted. */
  | {name: 'ignored'}
  /** One tap done; a second one soon makes it a double tap. */
  | {name: 'tapped'}
  /** The second or later tap of a series is down. */
  | {name: 'skipping'; zone: Zone}
  /** Between the taps of a series. */
  | {name: 'betweenSkips'};

/** One finger seeks, dims or changes volume; two fingers zoom; holding still speeds up. */
export class PlayerGestures {
  private state: State = {name: 'idle'};
  private timer: ReturnType<typeof setTimeout> | undefined;
  private last: Touch[] = [];
  private width = 1;
  private height = 1;

  constructor(private readonly handler: GestureHandler) {}

  resize(width: number, height: number) {
    this.width = Math.max(width, 1);
    this.height = Math.max(height, 1);
  }

  down(touches: Touch[]) {
    const {state} = this;
    const first = touches[0];
    if (state.name === 'tapped' || state.name === 'betweenSkips') {
      const zone = this.zoneOf(first.x);
      this.enter({name: 'skipping', zone});
      this.handler.onDoubleTap(zone);
    } else if (state.name === 'idle') {
      this.enter({name: 'undecided', down: first});
      this.after(HOLD_MS, () => this.begin('hold', first));
    } else if (state.name === 'undecided' && touches.length >= 2) {
      this.begin('zoom', first);
    }
    this.last = touches;
  }

  move(touches: Touch[]) {
    if (this.state.name === 'undecided') {
      this.decide(this.state.down, touches);
    }
    // Read again: deciding may have started a drag.
    const {state} = this;
    if (state.name === 'dragging') {
      const {drag, origin} = state;
      const finger = touches.find(t => t.id === origin.id);
      if (drag === 'zoom') {
        this.zoom(touches);
      } else if (finger && drag === 'seek') {
        this.handler.onDrag(drag, (finger.x - origin.x) / this.width);
      } else if (finger && drag !== 'hold') {
        this.handler.onDrag(drag, (origin.y - finger.y) / this.height);
      }
    }
    this.last = touches;
  }

  /** @param touches the fingers still down. */
  up(touches: Touch[]) {
    this.last = touches;
    if (touches.length > 0) {
      return;
    }
    const {state} = this;
    switch (state.name) {
      case 'undecided':
        if (this.handler.doubleTapEnabled()) {
          this.enter({name: 'tapped'});
          this.after(DOUBLE_TAP_MS, () => {
            this.enter({name: 'idle'});
            this.handler.onTap();
          });
        } else {
          this.enter({name: 'idle'});
          this.handler.onTap();
        }
        break;
      case 'dragging':
        this.enter({name: 'idle'});
        this.handler.onEnd(state.drag);
        break;
      case 'skipping':
        if (state.zone === 'center') {
          this.enter({name: 'idle'});
        } else {
          this.enter({name: 'betweenSkips'});
          this.after(KEEP_SKIPPING_MS, () => this.enter({name: 'idle'}));
        }
        break;
      case 'ignored':
        this.enter({name: 'idle'});
    }
  }

  /** The system took the touch away, or the screen is closing. */
  cancel() {
    const {state} = this;
    this.enter({name: 'idle'});
    this.last = [];
    if (state.name === 'dragging') {
      this.handler.onEnd(state.drag);
    }
  }

  private decide(down: Touch, touches: Touch[]) {
    const now = touches[0];
    const dx = now.x - down.x;
    const dy = now.y - down.y;
    if (Math.hypot(dx, dy) <= SLOP) {
      return;
    }
    if (down.y < SYSTEM_EDGE || down.y > this.height - SYSTEM_EDGE) {
      this.enter({name: 'ignored'});
    } else if (Math.abs(dx) > Math.abs(dy)) {
      this.begin('seek', now);
    } else {
      this.begin(down.x < this.width / 2 ? 'brightness' : 'volume', now);
    }
  }

  private begin(drag: Drag, origin: Touch) {
    this.enter(this.handler.onStart(drag) ? {name: 'dragging', drag, origin} : {name: 'ignored'});
  }

  private zoom(touches: Touch[]) {
    // Only fingers present both now and a moment ago say anything about movement.
    const pairs = touches.flatMap(now => {
      const before = this.last.find(t => t.id === now.id);
      return before ? [{now, before}] : [];
    });
    if (pairs.length < 2) {
      return;
    }
    const before = spreadOf(pairs.map(p => p.before));
    const now = spreadOf(pairs.map(p => p.now));
    const scale = before.size > 0 ? now.size / before.size : 1;
    this.handler.onZoom(clamp(scale, 0.5, 2), now.x - before.x, now.y - before.y);
  }

  private zoneOf(x: number): Zone {
    if (x < this.width * 0.35) {
      return 'left';
    }
    return x > this.width * 0.65 ? 'right' : 'center';
  }

  private enter(state: State) {
    clearTimeout(this.timer);
    this.state = state;
  }

  private after(ms: number, action: () => void) {
    this.timer = setTimeout(action, ms);
  }
}

/** The middle of some touches, and their average distance from it. */
function spreadOf(touches: Touch[]) {
  const x = touches.reduce((sum, t) => sum + t.x, 0) / touches.length;
  const y = touches.reduce((sum, t) => sum + t.y, 0) / touches.length;
  const size = touches.reduce((sum, t) => sum + Math.hypot(t.x - x, t.y - y), 0) / touches.length;
  return {x, y, size};
}
