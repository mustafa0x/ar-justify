# Arabic browser test font

`noto-naskh-arabic.woff2` is Noto Naskh Arabic from [google/fonts at `4662aa0`](https://github.com/google/fonts/tree/4662aa00aa3cbe69de11428b65ead922c2ab9683/ofl/notonaskharabic), under the [SIL Open Font License](OFL.txt). It is the regular (weight 400) instance, subset to space and the Arabic block (U+0600–06FF) with all layout features retained.

With FontTools and Brotli installed, reproduce from the upstream TTF:

```sh
fonttools varLib.instancer 'NotoNaskhArabic[wght].ttf' wght=400 -o regular.ttf
pyftsubset regular.ttf --unicodes=U+0020,U+0600-06FF --layout-features='*' --flavor=woff2 --output-file=noto-naskh-arabic.woff2
```
