/**
 * watchz (React Native version)
 * The entry point React Native looks for. It only registers App.tsx.
 */
import {AppRegistry} from 'react-native';
import App from './App';
import {name as appName} from './app.json';

AppRegistry.registerComponent(appName, () => App);
