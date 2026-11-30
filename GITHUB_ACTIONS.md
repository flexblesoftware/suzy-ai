# GitHub Actions CI/CD Workflows

- Existing repository workflows in `.github/workflows/` are preserved untouched during in-place upgrades.
- Push via `./install_update.sh` triggers automated signed release APK builds.
- Monitor live build status with `gh run watch` and download signed APKs via `gh release download --pattern "*.apk" -D /sdcard/Download --clobber`.
