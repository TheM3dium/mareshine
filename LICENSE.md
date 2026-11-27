# Licenses

Mareshine combines work from several projects, each under its own terms.

- **The source in this repository** is under free licenses throughout: Mareshine's own code and the
  PC port are MIT, the decompilation is CC0, and the patches that adapt the mods' code
  (`platform/mods/eclipse/*.patch`) are GPL-3.0 like the code they change. The table below lists
  every part.
- **The released app (APK)** also contains the code of the mods it can play (BetterSunshineEngine,
  Super Mario Eclipse and the others in the table), which is GPL-3.0. A build that includes it, and
  so every released APK, is distributed under the **GNU General Public License, version 3** as a
  whole. Its complete source is this repository together with the mod sources at the revisions
  pinned in [cmake/eclipse.cmake](cmake/eclipse.cmake); the license text is in
  [android/app/src/main/assets/licenses/gpl-3.0.txt](android/app/src/main/assets/licenses/gpl-3.0.txt)
  and in the APK. A build without the mods' code (the default, without `-Pmareshine.eclipse=ON`)
  contains no GPL code.

| Part | Origin | License |
| --- | --- | --- |
| The game port itself since Mareshine 2.0: graphics layer, platform layer, Android loader, port patches and tools | [chasem-dev/sms-pc-port](https://github.com/chasem-dev/sms-pc-port) | MIT, see [below](#sms-pc-port) |
| The decompilation (`decomp/` submodule) | [chasem-dev/sms-english](https://github.com/chasem-dev/sms-english), based on [doldecomp/sms](https://github.com/doldecomp/sms) | CC0 1.0 (public domain dedication) |
| The GameCube touch button shapes (`platform/pad/touch_gamecube.h`, traced from its pictures in `tools/touch-gamecube/`) | [m-overlay](https://github.com/bkacjios/m-overlay) by Bkacjios | MIT, `tools/touch-gamecube/LICENSE-m-overlay` |
| Mareshine's own changes and additions | this repository | MIT, see [below](#mareshine) |
| The code of the mods the released app can play. Not in this repository: fetched when the app is built with `-Pmareshine.eclipse=ON`, at the revisions in [cmake/eclipse.cmake](cmake/eclipse.cmake), and adapted by the patches in `platform/mods/eclipse/` (which carry parts of that code and are GPL-3.0 too) | [BetterSunshineEngine](https://github.com/JoshuaMKW/BetterSunshineEngine), [Super Mario Eclipse](https://github.com/JoshuaMKW/super-mario-eclipse), [BetterSunshineMoveset](https://github.com/JoshuaMKW/BetterSunshineMoveset), [SunshineHeaderInterface](https://github.com/JoshuaMKW/SunshineHeaderInterface) and [Super Mario Sunburn](https://github.com/JoshuaMKW/Super-Mario-Sunburn) by JoshuaMKW and their contributors | GPL-3.0, each repository's `LICENSE` |
| Third-party libraries (SDL2, stb, bcdec, Khronos headers) | their projects | their own licenses: SDL2 (zlib) is downloaded at build time and keeps its `LICENSE.txt`; stb and bcdec carry theirs at the end of `platform/gx/src/third_party/stb_image.h` and `bcdec.h`; the Khronos headers in `platform/gx/third_party/` in their files |

## Where Mareshine started

Mareshine 1.x started from [jbcgames/sms-android](https://github.com/jbcgames/sms-android), the
first Android port of the game. Its launcher and settings were rewritten step by step as Mareshine
2.x was optimized, so the current source no longer contains them. sms-android states no license
and all rights to it remain with its author; a license has been requested
([jbcgames/sms-android#6](https://github.com/jbcgames/sms-android/issues/6)). Its files are still
part of this repository's history (October 2026) and of the releases up to 2.2.0.

*Super Mario Sunshine* and all related names, characters and assets belong to Nintendo. None of
the game's data is part of this repository; the game is read from the player's own disc image.

## Mareshine

MIT License

Copyright (c) 2026 TheM3dium

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

This license covers only Mareshine's own changes and additions, not the parts listed above that
come from other projects.

## sms-pc-port

MIT License

Copyright (c) 2026 SoftwareAura LLC

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
