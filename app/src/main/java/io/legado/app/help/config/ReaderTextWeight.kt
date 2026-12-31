package io.legado.app.help.config

/** Zero is the persisted legacy sentinel, not a valid weight. */
internal fun resolveReaderTextWeight(weight: Int, legacyBold: Int): Int =
    if (weight in 100..900) weight else when (legacyBold) {
        1 -> 700
        2 -> 300
        else -> 400
    }

/** Keep a nearest legacy style for older applications and the original title relationship. */
internal fun legacyTextBold(weight: Int): Int = when {
    weight < 350 -> 2
    weight >= 550 -> 1
    else -> 0
}
