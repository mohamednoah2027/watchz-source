/**
 * watchz (React Native version) - App.tsx
 *
 * The whole app is three screens:
 *   home  -> two buttons: share my screen, or join with a code
 *   host  -> the QR code, the address, the viewer count, and a stop button
 *   watch -> join with a code (paste it or scan it), then the native viewer opens
 *
 * There is no navigation library on purpose: a single state variable is enough,
 * and it keeps the code easy to read.
 */
import React, {useState} from 'react';
import {SafeAreaView, StatusBar, StyleSheet} from 'react-native';

import {colors} from './src/theme';
import HomeScreen from './src/screens/HomeScreen';
import HostScreen from './src/screens/HostScreen';
import WatchScreen from './src/screens/WatchScreen';

type Screen = 'home' | 'host' | 'watch';

export default function App(): React.JSX.Element {
  const [screen, setScreen] = useState<Screen>('home');

  return (
    <SafeAreaView style={styles.root}>
      <StatusBar barStyle="light-content" backgroundColor={colors.bg} />
      {screen === 'home' && (
        <HomeScreen
          onHost={() => setScreen('host')}
          onWatch={() => setScreen('watch')}
        />
      )}
      {screen === 'host' && <HostScreen onBack={() => setScreen('home')} />}
      {screen === 'watch' && <WatchScreen onBack={() => setScreen('home')} />}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  root: {flex: 1, backgroundColor: colors.bg},
});
