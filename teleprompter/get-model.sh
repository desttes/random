#!/bin/sh
# Downloads the offline English speech model (about 40 MB) into the app's assets.
set -eu
cd "$(dirname "$0")"
name=vosk-model-small-en-us-0.15
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl -fL --retry 3 -o "$tmp/model.zip" "https://alphacephei.com/vosk/models/$name.zip"
unzip -q "$tmp/model.zip" -d "$tmp"
mkdir -p app/src/main/assets
rm -rf app/src/main/assets/model
mv "$tmp/$name" app/src/main/assets/model
