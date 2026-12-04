# Haze

Copyright 2024, Christopher Banes and the Haze project contributors.
Licensed under the Apache License, Version 2.0; see Haze-LICENSE.txt.

The progressive Gaussian shader in ProgressiveBlurShader.kt is adapted from
Haze's ProgressiveBlurRenderEffect.kt, revision
193c0774f9f789343aeebcde8530d9c8bd828b81:
https://github.com/chrisbanes/haze/blob/193c0774f9f789343aeebcde8530d9c8bd828b81/haze-utils/src/commonMain/kotlin/dev/chrisbanes/haze/ProgressiveBlurRenderEffect.kt

The None / Auto / Fixed input scaling policy in BlurInputScale.kt is adapted
from Haze 1.7.3, HazeInputScale and calculateInputScaleFactor:
https://github.com/chrisbanes/haze/tree/1.7.3/haze/src/commonMain/kotlin/dev/chrisbanes/haze

ProgressiveBlur.kt adapts Haze's 20-stop eased gradient mask, scaled layer capture,
scaled blur radius and Android 12 masked-blur fallback to a content modifier.
Only the top strip is filtered; the remaining content retains its original resolution.
