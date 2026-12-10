/**
 * watchz (React Native) - Watchz.ts
 *
 * The JavaScript side of the bridge. Every function here calls one method in
 * WatchzModule.java (the native module with the same name).
 */
import {NativeModules} from 'react-native';

export type JoinInfo = {
  token: string;
  httpPort: number;
  screenPort: number;
  voicePort: number;
  ip: string;
  ips: string;
  payload: string; // "WOTCHZ1|screen|token|port|ips||"
};

export type HostStatus = {
  live: boolean;
  info: string;
  audio: string;
  frames: number;
  viewers: number;
  listeners: number;
  screenPort: number;
  voicePort: number;
  token: string;
  ips: string;
  voiceOpen: boolean;
};

const N = NativeModules.Watchz;

export const Watchz = {
  /** Start the servers (screen + voice + manifest) and get the join code. */
  startServers(): Promise<JoinInfo> {
    return N.startServers();
  },

  /** Ask Android for the screen capture permission and start the service. */
  requestScreenShare(): Promise<boolean> {
    return N.requestScreenShare();
  },

  /** Stop everything. */
  stopShare(): void {
    N.stopShare();
  },

  /** Live numbers for the host screen. */
  getStatus(): Promise<HostStatus> {
    return N.getStatus();
  },

  /** The QR picture (a data: URL) for the join code. */
  qrDataUrl(text: string): Promise<string> {
    return N.qrDataUrl(text);
  },

  /** Guest: read a code, find the host, open the watch-only viewer. */
  watchFromCode(code: string): Promise<string> {
    return N.watchFromCode(code);
  },

  /** Open the QR scanner and get the text inside the code. */
  scanQr(): Promise<string> {
    return N.scanQr();
  },
};
