const { withPodfile } = require('expo/config-plugins');

// Xcode 27 rejects targets below iOS 15, but some pods (Stripe, SDWebImage,
// ReachabilitySwift) still declare older ones. Raise them to the app's minimum.
const MARKER = '# Raise pods below the app deployment target (Xcode 27)';

const SNIPPET = `
    ${MARKER}
    min_ios = podfile_properties['ios.deploymentTarget'] || '15.1'
    installer.pods_project.targets.each do |target|
      target.build_configurations.each do |build_config|
        current = build_config.build_settings['IPHONEOS_DEPLOYMENT_TARGET']
        if current && Gem::Version.new(current) < Gem::Version.new(min_ios)
          build_config.build_settings['IPHONEOS_DEPLOYMENT_TARGET'] = min_ios
        end
      end
    end`;

module.exports = function withMinimumPodDeploymentTarget(config) {
  return withPodfile(config, (config) => {
    const { contents } = config.modResults;
    if (contents.includes(MARKER)) return config;

    const anchor = /react_native_post_install\([\s\S]*?\n\s*\)/;
    if (!anchor.test(contents)) {
      throw new Error('withMinimumPodDeploymentTarget: react_native_post_install not found in Podfile');
    }
    config.modResults.contents = contents.replace(anchor, (match) => `${match}\n${SNIPPET}`);
    return config;
  });
};
