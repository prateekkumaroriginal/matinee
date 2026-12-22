import {AppRegistry} from 'react-native';
import {LibraryApp} from './src/library/LibraryApp';
import {PlayerApp} from './src/player/PlayerApp';

// Two Android activities, one JavaScript runtime. The player has its own activity so that it can
// float over the library, turn on its own, and be opened by other apps.
AppRegistry.registerComponent('Matinee', () => LibraryApp);
AppRegistry.registerComponent('MatineePlayer', () => PlayerApp);
