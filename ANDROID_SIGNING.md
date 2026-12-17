# Permanent Android signing

GitHub Actions requires the repository secret `SCP_ANDROID_SIGNING`.
Its value is a single line: `password:base64-of-PKCS12-keystore`.
The key alias must be `scp-messenger`. Use the same key and password for all future updates.
Never commit the secret or keystore, publish it as an artifact, or print it in workflow logs.
Keep a secure offline backup. Losing the key prevents updates to installed builds.
The workflow builds a signed release APK, checks its certificate against the keystore and publishes only the APK.
Without the secret, CI intentionally fails rather than publishing an incompatible debug APK.
Previous debug builds may have different signing certificates; a new key cannot update those installations.
Do not uninstall an old app containing important local data without a migration plan.
