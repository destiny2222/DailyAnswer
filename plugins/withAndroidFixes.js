const fs = require("fs");
const path = require("path");
const {
  withAndroidManifest,
  withAndroidStyles,
  withAppBuildGradle,
  withDangerousMod,
  withGradleProperties,
  withMainApplication,
} = require("expo/config-plugins");

const REQUIRED_PERMISSIONS = [
  "android.permission.FOREGROUND_SERVICE",
  "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
  "android.permission.POST_NOTIFICATIONS",
];

const REMOVED_PERMISSIONS = [
  "android.permission.FOREGROUND_SERVICE_MICROPHONE",
];

// Remove expo-audio's unused foreground services so only DevotionalAudioService is declared.
const REMOVED_SERVICES = [
  "expo.modules.audio.service.AudioControlsService",
  "expo.modules.audio.service.AudioRecordingService",
];

const DEVOTIONAL_SERVICE_NAME = ".DevotionalAudioService";

const KOTLIN_FILES = [
  "DevotionalAudioService.kt",
  "DevotionalAudioModule.kt",
  "DevotionalAudioPackage.kt",
];

const CXX_CLEAN_MARKER = 'appCxxDir = layout.projectDirectory.dir(".cxx").asFile';
const CXX_CLEAN_SNIPPET = `
// Work around React Native New Architecture / AGP clean-order issue where library
// codegen/jni directories are deleted before :app:externalNativeBuildClean* runs Ninja.
def ${CXX_CLEAN_MARKER}
tasks.matching { it.name.startsWith("externalNativeBuildClean") }.configureEach {
    doFirst {
        if (appCxxDir.exists()) {
            appCxxDir.deleteDir()
        }
    }
}
`;

function withDevotionalAudioManifest(config) {
  return withAndroidManifest(config, (config) => {
    const manifest = config.modResults.manifest;
    manifest.$ = manifest.$ || {};
    if (!manifest.$["xmlns:tools"]) {
      manifest.$["xmlns:tools"] = "http://schemas.android.com/tools";
    }

    const managedPermissions = new Set([
      ...REQUIRED_PERMISSIONS,
      ...REMOVED_PERMISSIONS,
    ]);
    manifest["uses-permission"] = (manifest["uses-permission"] || []).filter(
      (item) => !managedPermissions.has(item.$?.["android:name"])
    );

    for (const permission of REQUIRED_PERMISSIONS) {
      manifest["uses-permission"].push({
        $: { "android:name": permission },
      });
    }

    for (const permission of REMOVED_PERMISSIONS) {
      manifest["uses-permission"].push({
        $: {
          "android:name": permission,
          "tools:node": "remove",
        },
      });
    }

    const application = manifest.application?.[0];
    if (application) {
      const managedServices = new Set([
        ...REMOVED_SERVICES,
        DEVOTIONAL_SERVICE_NAME,
      ]);
      application.service = (application.service || []).filter(
        (item) => !managedServices.has(item.$?.["android:name"])
      );

      application.service.push({
        $: {
          "android:name": DEVOTIONAL_SERVICE_NAME,
          "android:exported": "false",
          "android:foregroundServiceType": "mediaPlayback",
        },
      });

      for (const service of REMOVED_SERVICES) {
        application.service.push({
          $: {
            "android:name": service,
            "tools:node": "remove",
          },
        });
      }
    }

    return config;
  });
}

function withDevotionalAudioNativeFiles(config) {
  config = withDangerousMod(config, [
    "android",
    async (config) => {
      const projectRoot = config.modRequest.projectRoot;
      const packageName =
        config.android?.package || "com.thedailyanswer";
      const packagePath = path.join(
        config.modRequest.platformProjectRoot,
        "app/src/main/java",
        ...packageName.split(".")
      );
      fs.mkdirSync(packagePath, { recursive: true });

      const sourceDir = path.join(projectRoot, "plugins/android");
      for (const fileName of KOTLIN_FILES) {
        const src = path.join(sourceDir, fileName);
        const dest = path.join(packagePath, fileName);
        fs.copyFileSync(src, dest);
      }

      return config;
    },
  ]);

  config = withMainApplication(config, (config) => {
    const contents = config.modResults.contents;
    if (!contents.includes("DevotionalAudioPackage()")) {
      config.modResults.contents = contents.replace(
        "PackageList(this).packages.apply {",
        "PackageList(this).packages.apply {\n              add(DevotionalAudioPackage())"
      );
    }
    return config;
  });

  return config;
}

function withGradleCleanAndMemoryFixes(config) {
  config = withAppBuildGradle(config, (config) => {
    if (!config.modResults.contents.includes(CXX_CLEAN_MARKER)) {
      config.modResults.contents += CXX_CLEAN_SNIPPET;
    }
    config.modResults.contents = config.modResults.contents.replace(
      'getDefaultProguardFile("proguard-android.txt")',
      'getDefaultProguardFile("proguard-android-optimize.txt")'
    );
    return config;
  });

  config = withGradleProperties(config, (config) => {
    const jvmArgsProp = config.modResults.find(
      (item) => item.type === "property" && item.key === "org.gradle.jvmargs"
    );
    const value = "-Xmx4096m -XX:MaxMetaspaceSize=1536m";
    if (jvmArgsProp) {
      jvmArgsProp.value = value;
    } else {
      config.modResults.push({
        type: "property",
        key: "org.gradle.jvmargs",
        value,
      });
    }
    return config;
  });

  return config;
}

function withEdgeToEdgeStylesCleanup(config) {
  const deprecatedStyleItems = new Set([
    "android:statusBarColor",
    "android:navigationBarColor",
  ]);

  return withAndroidStyles(config, (config) => {
    const styles = config.modResults.resources?.style || [];
    for (const style of styles) {
      if (style.$?.name === "AppTheme" && Array.isArray(style.item)) {
        style.item = style.item.filter(
          (item) => !deprecatedStyleItems.has(item.$?.name)
        );
      }
    }
    return config;
  });
}

module.exports = function withAndroidFixes(config) {
  config = withDevotionalAudioManifest(config);
  config = withDevotionalAudioNativeFiles(config);
  config = withGradleCleanAndMemoryFixes(config);
  config = withEdgeToEdgeStylesCleanup(config);
  return config;
};
