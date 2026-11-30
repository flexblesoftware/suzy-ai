# GitHub Release In-App Update System

- Configure your `GitHub Owner` and `Repository Name` in **Settings > 3. GitHub Updates & Mandatory Gate**.
- `GitHubReleaseGate.kt` queries `https://api.github.com/repos/{owner}/{repo}/releases/latest` and compares `tag_name` with `BuildConfig.VERSION_NAME`.
- Stable releases trigger the mandatory update gate unless `[optional]` is present in the release notes, with a safe offline bypass.
