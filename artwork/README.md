# YTDown launcher artwork

`ytdown-icon-original.png` is the original approved pixel YTD artwork with the
bright green download arrow, restored from the original design saved on 2026-12-04.
Keep this source image unchanged; do not replace it with a vector reconstruction.

The launcher uses `drawable-nodpi/ytdown_launcher_artwork.png` (432 × 432),
centered at 72 dp in the adaptive icon's 108 dp layer. This keeps both the lettering
and arrow inside circular and rounded launcher masks. The 192 × 192
`mipmap-xxxhdpi/ic_launcher.png` is the non-adaptive fallback.

To regenerate the packaged images with ImageMagick, run from the repository root:

```sh
magick artwork/ytdown-icon-original.png -resize 432x432 app/src/main/res/drawable-nodpi/ytdown_launcher_artwork.png
magick artwork/ytdown-icon-original.png -resize 192x192 app/src/main/res/mipmap-xxxhdpi/ic_launcher.png
```

## Header logo

`ytdown-logo-original.png` is the original transparent YTDown wordmark with the
green arrow. The header displays `drawable-nodpi/ytdown_header_logo.png` in an
ImageView using FIT_CENTER, preserving its aspect ratio within the available
header width and 60 dp height, including on narrow screens. The previous manual
Canvas reconstruction has been removed. Regenerate the packaged logo with:

```sh
magick artwork/ytdown-logo-original.png -trim +repage -resize 1200x app/src/main/res/drawable-nodpi/ytdown_header_logo.png
```
