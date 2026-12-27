#!/usr/bin/env bash
# Prints each screenshot into the job log as one base64 line ("SHOT <name> <base64 jpeg>"), so
# they can be read from the log where downloading the artifact isn't possible. The artifact
# still holds the full-size PNGs.
set -euo pipefail
dir="$1"
for f in "$dir"/*.png; do
  name=$(basename "$f" .png)
  if command -v convert >/dev/null 2>&1; then
    convert "$f" -resize '1280x1280>' -quality 78 "/tmp/$name.jpg"
    data=$(base64 -w0 "/tmp/$name.jpg")
  else
    data=$(base64 -w0 "$f")
  fi
  echo "SHOT $name $data"
done
