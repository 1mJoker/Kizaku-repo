# Kizaku Repository Custom Video & Image Icon Paths

Place your custom media files directly inside these folders in your `Kizaku-repo` GitHub repository.
Kestrel's `ZakuRepoManager` automatically resolves relative paths against your `repo.json` base URL.

## 1. Main Repository Icon (Required Image + Optional Video)
- **Repository Icon Video**: `Kizaku-repo/assets/media/repo-icon.mp4` (recommended: MP4 H.264 or WebM, square 512x512, <= 5 MB, <= 15s, muted loop)
- **Repository Icon Fallback Image**: `Kizaku-repo/assets/media/repo-icon.png` (shown instantly before video buffers or when battery/data saver is on)
- **Repository Banner Video (Optional)**: `Kizaku-repo/assets/media/repo-banner.mp4`
- **Repository Banner Fallback Image (Optional)**: `Kizaku-repo/assets/media/repo-banner.png`

## 2. Community Extension Developer Profile Media
When community developers submit a Pull Request to add their extension, they create a folder under `assets/developers/<handle>/`:
- **Developer Profile Video**: `Kizaku-repo/assets/developers/<handle>/profile.mp4`
- **Developer Profile Image**: `Kizaku-repo/assets/developers/<handle>/profile.png`
And register their profile inside `Kizaku-repo/repo.json` under `"developers": [ ... ]`.

## 3. Individual Provider Animated Icon (Optional)
- `Kizaku-repo/assets/providers/<provider-slug>/icon.mp4`
- `Kizaku-repo/assets/providers/<provider-slug>/icon.png`
