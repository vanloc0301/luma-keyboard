package dev.luma.keyboard.ibbkey

import dev.luma.keyboard.engine.EditorPolicy
import dev.luma.keyboard.settings.KeyboardPreferences

/** Product switches applied at iBBKey's entry points; Luma's glide engine and preference remain available upstream. */
object IBBKeyFeatures {
    fun keyboardPreferences(prefs: KeyboardPreferences): KeyboardPreferences =
        if (prefs.glide) prefs.copy(glide = false) else prefs

    fun allowsEditingTools(policy: EditorPolicy): Boolean =
        (policy.compose || policy.vietnameseInUrl) && !policy.noLearning

    fun allowsFlick(policy: EditorPolicy): Boolean =
        (policy.smartTyping || policy.vietnameseInUrl) && !policy.noLearning
}
