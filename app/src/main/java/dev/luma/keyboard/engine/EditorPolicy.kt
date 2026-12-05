package dev.luma.keyboard.engine

/** Android input type bits, kept independent of Android so all policy cases run on the JVM. */
data class EditorPolicy(val inputType: Int, val imeOptions: Int = 0) {
    private val typeClass = inputType and 0xf
    private val variation = inputType and 0xff0
    val password = (typeClass == 1 && variation in setOf(0x80, 0x90, 0xe0)) || (typeClass == 2 && variation == 0x10)
    val numeric = typeClass == 2 || typeClass == 3 || typeClass == 4
    val phone = typeClass == 3
    val decimal = typeClass == 2 && inputType and 0x2000 != 0
    val signed = typeClass == 2 && inputType and 0x1000 != 0
    val email = typeClass == 1 && variation in setOf(0x20, 0xd0)
    val url = typeClass == 1 && variation == 0x10
    val raw = typeClass == 0
    val multiline = inputType and 0x20000 != 0
    val noLearning = password || imeOptions and 0x1000000 != 0
    // SHORT_MESSAGE is prose too; NO_SUGGESTIONS must not disable Vietnamese input.
    val compose = typeClass == 1 && !password && !email && !url
    // Address bars (URL variation) double as search boxes: Telex only (no learning/suggestions); InputSession keeps domains literal.
    val vietnameseInUrl = url && !password
    val smartTyping = compose && inputType and 0x80000 == 0
    val action = imeOptions and 0xff
    val actionLabel get() = if (imeOptions and 0x40000000 != 0) "return" else when(action) {
        2 -> "go"; 3 -> "search"; 4 -> "send"; 5 -> "next"; 6 -> "done"; 7 -> "previous"; else -> "return"
    }
}
