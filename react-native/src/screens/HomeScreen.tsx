/**
 * watchz (React Native) - HomeScreen.tsx
 * The first screen: one button to share your screen, one to join with a code.
 */
import React from 'react';
import {StyleSheet, Text, TouchableOpacity, View} from 'react-native';

import {T} from '../text';
import {colors, sizes} from '../theme';

type Props = {
  onHost: () => void;
  onWatch: () => void;
};

export default function HomeScreen({onHost, onWatch}: Props): React.JSX.Element {
  return (
    <View style={styles.wrap}>
      <Text style={styles.logo}>{T.app}</Text>
      <Text style={styles.tag}>{T.tagline}</Text>

      <TouchableOpacity style={[styles.btn, styles.primary]} onPress={onHost}>
        <Text style={styles.btnText}>{T.shareScreen}</Text>
      </TouchableOpacity>

      <TouchableOpacity style={[styles.btn, styles.second]} onPress={onWatch}>
        <Text style={styles.btnText}>{T.join}</Text>
      </TouchableOpacity>

      <Text style={styles.note}>{T.note}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: {flex: 1, padding: sizes.pad, justifyContent: 'center'},
  logo: {color: colors.green, fontSize: 40, fontWeight: '800', textAlign: 'center'},
  tag: {color: colors.dim, fontSize: sizes.body, textAlign: 'center', marginTop: 8, marginBottom: 40},
  btn: {paddingVertical: 18, borderRadius: sizes.radius, alignItems: 'center', marginTop: 14},
  primary: {backgroundColor: colors.green},
  second: {backgroundColor: colors.card, borderWidth: 1, borderColor: colors.line},
  btnText: {color: '#04140a', fontSize: sizes.body, fontWeight: '700'},
  note: {color: colors.dim, fontSize: sizes.small, textAlign: 'center', marginTop: 36},
});
