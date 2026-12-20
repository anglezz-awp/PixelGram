# PixelGram

PixelGram is a Telegram client mod maintained for Windows and Android in one repository.

## Projects

| Directory | Project |
| --- | --- |
| [windows/](windows/) | Windows desktop client, based on Telegram Desktop. See its [README](windows/README.md) for features and build instructions. |
| [android/](android/) | Android client, based on Telegram for Android. See its [README](android/README.md) for details. |

## Downloads

Stable installers and APKs are available in [Releases](https://github.com/anglezz-awp/PixelGram/releases).

## Building

Initialize dependencies after cloning

```sh
git submodule update --init --recursive
```

Build each client from its own directory. Platform-specific dependencies and instructions are in the corresponding project documentation. Keep local signing keys and service credentials outside Git.

The previous Android branch remains available as `pixelgram-android` for reference. Both project histories are reachable from the monorepo merge commit.
