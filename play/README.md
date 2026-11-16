# Play Store assets

Upload-ready files for the Play listing (2026-11-16). The listing text, form answers and upload
steps are in Greg's "Play Store listing kit" doc.

| File | Play slot | Spec |
|---|---|---|
| `graphics/icon-512.png` | App icon | 512×512, 32-bit PNG (same design as the launcher icon) |
| `graphics/feature-1024x500.jpg` | Feature graphic | 1024×500 JPEG, no alpha |
| `screenshots/phone/*.jpg` | Phone screenshots (order = file number) | 1080×1920 (widgets 1080×1440), no alpha |
| `screenshots/wear/*.jpg` | Wear OS screenshots | 454×454 (1:1), unframed, no alpha |

Screenshots come from the release builds on the emulators: phone `Medium_Phone_API_37.0` with
demo-mode status bar; watch `Wear_Large_Round_API_37.0`. Ponta Delgada (Azores) was used for the
dusk shots, Baltimore (manual coordinates) for the afternoon one. Phone shots are cropped from
1080×2400 because Play allows at most a 2:1 aspect ratio.

## Re-rendering the graphics

`icon.html` and `feature.html` are the sources. Render with headless Chrome, then convert the
feature graphic to JPEG:

```sh
C="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"; D=$(mktemp -d); cd play/graphics
"$C" --headless=new --user-data-dir=$D --hide-scrollbars --force-device-scale-factor=1 \
  --window-size=512,512 --default-background-color=00000000 --screenshot=$PWD/icon-512.png file://$PWD/icon.html
"$C" --headless=new --user-data-dir=$D --hide-scrollbars --force-device-scale-factor=1 \
  --window-size=1024,500 --screenshot=/tmp/feature.png file://$PWD/feature.html
sips -s format jpeg -s formatOptions 100 /tmp/feature.png --out feature-1024x500.jpg
```

The icon's SVG has `opacity:.996` so Chrome keeps the alpha channel (Play asks for a 32-bit PNG).
