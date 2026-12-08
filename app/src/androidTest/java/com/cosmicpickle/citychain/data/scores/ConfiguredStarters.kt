package com.cosmicpickle.citychain.data.scores

import androidx.test.platform.app.InstrumentationRegistry

internal val configuredStarters get() =
    HighScoresStorage.starters(InstrumentationRegistry.getInstrumentation().targetContext.resources)
