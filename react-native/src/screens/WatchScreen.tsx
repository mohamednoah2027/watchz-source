/**
 * watchz (React Native) - WatchScreen.tsx
 *
 * The guest screen. Two ways to join:
 *   - scan the QR on the host's phone
 *   - paste the code
 * Both end in the same place: WatchzModule reads the code, asks the host for
 * /api/manifest (which tells it the screen and voice ports), and opens the
 * watch-only viewer activity.
 */
import React, {useState} from 'react';
import {
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View,
} from 'react-native';

import {T} from '../text';
import {colors, sizes} from '../theme';
import {Watchz} from '../native/Watchz';

type Props = {onBack: () => void};

export default function WatchScreen({onBack}: Props): React.JSX.Element {
  const [code, setCode] = useState('');
  const [err, setErr] = useState('');
  const [busy, setBusy] = useState(false);

  async function join(text: string) {
    if (!text.trim()) {
      setErr(T.needCode);
      return;
    }
    setErr('');
    setBusy(true);
    try {
      await Watchz.watchFromCode(text.trim());
    } catch (e: any) {
      if (e?.code === 'badcode') setErr(T.badCode);
      else if (e?.code === 'noscreen') setErr(T.hostNotFound);
      else setErr(String(e?.message || e));
    } finally {
      setBusy(false);
    }
  }

  async function scan() {
    setErr('');
    try {
      const text = await Watchz.scanQr();
      setCode(text);
      await join(text);
    } catch (e: any) {
      if (e?.code !== 'cancel') setErr(String(e?.message || e));
    }
  }

  return (
    <View style={styles.wrap}>
      <Text style={styles.title}>{T.join}</Text>

      <TouchableOpacity style={[styles.btn, styles.primary]} onPress={scan}>
        <Text style={styles.btnText}>{T.scanQr}</Text>
      </TouchableOpacity>

      <Text style={styles.or}>{T.pasteCode}</Text>
      <TextInput
        style={styles.input}
        value={code}
        onChangeText={setCode}
        placeholder={T.codePlaceholder}
        placeholderTextColor={colors.dim}
        autoCapitalize="none"
        autoCorrect={false}
        multiline
      />

      <TouchableOpacity
        style={[styles.btn, styles.second]}
        onPress={() => join(code)}
        disabled={busy}>
        <Text style={styles.btnText}>{busy ? '...' : T.start}</Text>
      </TouchableOpacity>

      {err ? <Text style={styles.err}>{err}</Text> : null}

      <TouchableOpacity onPress={onBack} style={styles.back}>
        <Text style={styles.backText}>{T.back}</Text>
      </TouchableOpacity>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: {flex: 1, padding: sizes.pad},
  title: {color: colors.text, fontSize: sizes.title, fontWeight: '800', marginTop: 8, marginBottom: 18},
  btn: {paddingVertical: 16, borderRadius: sizes.radius, alignItems: 'center', marginTop: 12},
  primary: {backgroundColor: colors.green},
  second: {backgroundColor: colors.card, borderWidth: 1, borderColor: colors.line},
  btnText: {color: '#04140a', fontSize: sizes.body, fontWeight: '700'},
  or: {color: colors.dim, fontSize: sizes.small, marginTop: 22, marginBottom: 6},
  input: {
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.line,
    borderRadius: sizes.radius,
    color: colors.text,
    padding: 12,
    minHeight: 70,
    fontSize: sizes.small,
  },
  err: {color: colors.red, fontSize: sizes.small, marginTop: 14},
  back: {marginTop: 'auto', paddingVertical: 14, alignItems: 'center'},
  backText: {color: colors.dim, fontSize: sizes.body},
});
