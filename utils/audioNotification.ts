import {
  DeviceEventEmitter,
  NativeModules,
  PermissionsAndroid,
  Platform,
} from "react-native";

export type AudioNotificationAction = "play" | "pause" | "stop";

interface DevotionalAudioNativeModule {
  show(title: string, artist: string, isPlaying: boolean): void;
  stop(): void;
}

const nativeModule: DevotionalAudioNativeModule | undefined =
  Platform.OS === "android"
    ? NativeModules.DevotionalAudioNotification
    : undefined;

let permissionRequested = false;

export async function ensureNotificationPermission(): Promise<boolean> {
  if (Platform.OS !== "android") return true;
  if (typeof Platform.Version === "number" && Platform.Version < 33) {
    return true;
  }

  try {
    const postNotifications = PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS;
    if (!postNotifications) return true;

    const alreadyGranted = await PermissionsAndroid.check(postNotifications);
    if (alreadyGranted) return true;

    if (permissionRequested) return false;
    permissionRequested = true;

    const result = await PermissionsAndroid.request(postNotifications);
    return result === PermissionsAndroid.RESULTS.GRANTED;
  } catch {
    return false;
  }
}

export async function showAudioNotification(params: {
  title?: string;
  artist?: string;
  isPlaying: boolean;
}): Promise<void> {
  if (Platform.OS !== "android" || !nativeModule) return;

  await ensureNotificationPermission();

  const title = params.title?.trim() || "Daily Answer Audio";
  const artist = params.artist?.trim() || "The Daily Answer";

  try {
    nativeModule.show(title, artist, params.isPlaying);
  } catch {
    // Best-effort notification display
  }
}

export function stopAudioNotification(): void {
  if (Platform.OS !== "android" || !nativeModule) return;
  try {
    nativeModule.stop();
  } catch {
    // Best-effort cleanup
  }
}

export function subscribeAudioNotificationActions(
  handler: (action: AudioNotificationAction) => void
): () => void {
  if (Platform.OS !== "android") {
    return () => {};
  }

  const subscription = DeviceEventEmitter.addListener(
    "DevotionalAudioAction",
    (action: string) => {
      if (action === "play" || action === "pause" || action === "stop") {
        handler(action);
      }
    }
  );

  return () => {
    subscription.remove();
  };
}
