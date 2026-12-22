import {PlayerGestures, type GestureHandler, type Touch} from '../src/player/gestures';

jest.useFakeTimers();

const finger = (x: number, y: number, id = 0): Touch => ({id, x, y});

function setUp(options: {refuse?: boolean; doubleTap?: boolean} = {}) {
  const log: string[] = [];
  const handler: GestureHandler = {
    doubleTapEnabled: () => options.doubleTap ?? true,
    onStart: drag => {
      log.push(`start ${drag}`);
      return !options.refuse;
    },
    onDrag: (drag, fraction) => log.push(`${drag} ${fraction.toFixed(2)}`),
    onZoom: (scale, x, y) => log.push(`zoom ${scale.toFixed(2)} ${x} ${y}`),
    onEnd: drag => log.push(`end ${drag}`),
    onTap: () => log.push('tap'),
    onDoubleTap: zone => log.push(`double ${zone}`),
  };
  const gestures = new PlayerGestures(handler);
  gestures.resize(1000, 400);
  const tap = (x: number) => {
    gestures.down([finger(x, 200)]);
    gestures.up([]);
  };
  return {gestures, log, tap};
}

test('a single tap waits to see whether a second one follows', () => {
  const {log, tap} = setUp();
  tap(500);
  expect(log).toEqual([]);
  jest.advanceTimersByTime(300);
  expect(log).toEqual(['tap']);
});

test('a single tap is immediate when double taps are off', () => {
  const {log, tap} = setUp({doubleTap: false});
  tap(500);
  expect(log).toEqual(['tap']);
});

test('tapping on keeps skipping, then taps count as single again', () => {
  const {log, tap} = setUp();
  [900, 900, 900].forEach(tap);
  expect(log).toEqual(['double right', 'double right']);
  jest.advanceTimersByTime(600);
  tap(900);
  jest.advanceTimersByTime(300);
  expect(log.slice(2)).toEqual(['tap']);
});

test('a centre double tap does not chain', () => {
  const {log, tap} = setUp();
  [500, 500, 500].forEach(tap);
  jest.advanceTimersByTime(300);
  expect(log).toEqual(['double center', 'tap']);
});

test('the direction and side decide what a swipe does', () => {
  const {gestures, log} = setUp();
  const swipe = (from: Touch, to: Touch, then: Touch) => {
    gestures.down([from]);
    gestures.move([to]);
    gestures.move([then]);
    gestures.up([]);
  };
  swipe(finger(500, 200), finger(520, 205), finger(620, 205));
  swipe(finger(100, 200), finger(100, 180), finger(100, 80));
  swipe(finger(900, 200), finger(900, 220), finger(900, 320));
  expect(log).toEqual([
    ...['start seek', 'seek 0.00', 'seek 0.10', 'end seek'],
    ...['start brightness', 'brightness 0.00', 'brightness 0.25', 'end brightness'],
    ...['start volume', 'volume 0.00', 'volume -0.25', 'end volume'],
  ]);
});

test('swipes from the very edge are left to the system bars', () => {
  const {gestures, log} = setUp();
  gestures.down([finger(500, 10)]);
  gestures.move([finger(500, 200)]);
  gestures.up([]);
  jest.runAllTimers();
  expect(log).toEqual([]);
});

test('holding still speeds up until the finger lifts', () => {
  const {gestures, log} = setUp();
  gestures.down([finger(500, 200)]);
  gestures.move([finger(503, 202)]);
  jest.advanceTimersByTime(400);
  gestures.move([finger(700, 200)]);
  gestures.up([]);
  expect(log).toEqual(['start hold', 'end hold']);
});

test('two fingers zoom around their middle', () => {
  const {gestures, log} = setUp();
  gestures.down([finger(400, 200)]);
  gestures.down([finger(400, 200), finger(600, 200, 1)]);
  gestures.move([finger(300, 200), finger(700, 200, 1)]);
  gestures.move([finger(310, 220), finger(710, 220, 1)]);
  gestures.up([finger(710, 220, 1)]);
  gestures.move([finger(800, 300, 1)]);
  gestures.up([]);
  expect(log).toEqual(['start zoom', 'zoom 2.00 0 0', 'zoom 1.00 10 20', 'end zoom']);
});

test('a gesture that is switched off does nothing, not even a tap', () => {
  const {gestures, log} = setUp({refuse: true});
  gestures.down([finger(500, 200)]);
  gestures.move([finger(600, 200)]);
  gestures.up([]);
  jest.runAllTimers();
  expect(log).toEqual(['start seek']);
});

test('a drag that is cut off still ends', () => {
  const {gestures, log} = setUp();
  gestures.down([finger(500, 200)]);
  gestures.move([finger(600, 200)]);
  gestures.cancel();
  expect(log.at(-1)).toBe('end seek');
});
