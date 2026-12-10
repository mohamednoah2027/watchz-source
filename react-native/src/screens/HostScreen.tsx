/**
 * watchz (React Native) - HostScreen.tsx
 *
 * The host screen, step by step:
 *   1. start the servers, get the join code
 *   2. show the code as a QR image (the native side makes the picture)
 *   3. ask Android for the screen capture permission
 *   4. poll the native status once a second and show the viewer count
 */
import React, {useEffect, useRef, useState} from 'react';
import {
  Image,
  PermissionsAndroid,
  Platform,
  StyleSheet,
  Text,
  TouchableOpacity,
  View,
} from 'react-native';

import {T} from '../text';
import {colors, sizes} from '../theme';
import {Watchz, HostStatus, JoinInfo} from '../native/Watchz';

type Props = {onBack: () => void};

export default function HostScreen({onBack}: Props): React.JSX.Element {
  const [info, setInfo] = useState<JoinInfo | null>(null);
  const [status, setStatus] = useState<HostStatus | null>(null);
  const [qr, setQr] = useState('');
  const [msg, setMsg] = useState(T.waiting);
  const [err, setErr] = useState('');
  const timer = useRef<ReturnType<typeof setInterval> | null>(null);

  useEffect(() => {
    start();
    return () => stopAll();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  /** Ask for the microphone permission, then start everything. */
  async function start() {
    try {
      if (Platform.OS === 'android') {
        await PermissionsAndroid.requestMultiple([
          PermissionsAndroid.PERMISSIONS.RECORD_AUDIO,
          PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS,
        ]);
      }
      const j = await Watchz.startServers();
      setInfo(j);
      setQr(await Watchz.qrDataUrl(j.payload));
      setMsg(T.waiting);
      await Watchz.requestScreenShare();
      setMsg(T.live);
      // poll the native side once a second, like the Java app does
      timer.current = setInterval(async () => {
        try {
          setStatus(await Watchz.getStatus());
        } catch (e) {
          // the service may be gone; ignore and keep the last numbers
        }
      }, 1000);
    } catch (e: any) {
      setErr(e?.code === 'cancel' ? '' : String(e?.message || e));
      setMsg(T.stopped);
    }
  }

  function stopAll() {
    if (timer.current) {
      clearInterval(timer.current);
      timer.current = null;
    }
    Watchz.stopShare();
  }

  function onStop() {
    stopAll();
    setMsg(T.stopped);
    onBack();
  }

  return (
    <View style={styles.wrap}>
      <Text style={styles.title}>{T.live}</Text>
      <Text style={styles.status}>{msg}</Text>
      {err ? <Text style={styles.err}>{T.error}: {err}</Text> : null}

      {info ? (
        <View style={styles.card}>
          <Text style={styles.label}>{T.joinCode}</Text>
          {/* The picture comes from QrUtil in the shared engine, so it is the
              exact same QR the Java app draws. */}
          {qr ? <Image style={styles.qr} source={{uri: qr}} /> : null}
          <Text style={styles.code} selectable>
            {info.payload}
          </Text>
          <Text style={styles.label}>{T.address}</Text>
          <Text style={styles.value}>
            {info.ip}:{info.httpPort}
          </Text>
        </View>
      ) : null}

      <View style={styles.row}>
        <Text style={styles.label}>{T.viewers}</Text>
        <Text style={styles.big}>{status ? status.viewers : 0}</Text>
      </View>
      <View style={styles.row}>
        <Text style={styles.label}>{T.frames}</Text>
        <Text style={styles.big}>{status ? status.frames : 0}</Text>
      </View>

      <TouchableOpacity style={[styles.btn, styles.red]} onPress={onStop}>
        <Text style={styles.btnText}>{T.stop}</Text>
      </TouchableOpacity>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: {flex: 1, padding: sizes.pad},
  title: {color: colors.text, fontSize: sizes.title, fontWeight: '800', marginTop: 8},
  status: {color: colors.dim, fontSize: sizes.body, marginTop: 4},
  err: {color: colors.red, fontSize: sizes.small, marginTop: 6},
  card: {backgroundColor: colors.card, borderRadius: sizes.radius, padding: 14, marginTop: 16},
  label: {color: colors.dim, fontSize: sizes.small},
  value: {color: colors.text, fontSize: sizes.body, marginBottom: 8},
  code: {color: colors.text, fontSize: sizes.small, marginVertical: 10},
  qr: {width: 220, height: 220, alignSelf: 'center', backgroundColor: '#fff', marginVertical: 10},
  row: {flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', marginTop: 14},
  big: {color: colors.green, fontSize: 24, fontWeight: '800'},
  btn: {paddingVertical: 16, borderRadius: sizes.radius, alignItems: 'center', marginTop: 24},
  red: {backgroundColor: colors.red},
  btnText: {color: '#fff', fontSize: sizes.body, fontWeight: '700'},
});
