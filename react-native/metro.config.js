const {getDefaultConfig, mergeConfig} = require('@react-native/metro-config');

/** Default Metro config. Nothing special here. */
const config = {};

module.exports = mergeConfig(getDefaultConfig(__dirname), config);
