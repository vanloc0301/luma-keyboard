package dev.luma.keyboard.engine

enum class InputLanguage(val label: String,val tag: String,val shortLabel: String) {
    TELEX("Tiếng Việt · Telex","vi-VN","Telex"),
    VNI("Tiếng Việt · VNI","vi-VN","VNI"),
    ENGLISH("English · QWERTY","en-US","English"),
    CHINESE_PINYIN("简体中文 · Pinyin","zh-Hans","中文 · 拼音"),
    JAPANESE_HIRAGANA("日本語 · Hiragana (Romaji)","ja","日本語 · ひらがな"),
    JAPANESE_KATAKANA("日本語 · Katakana (Romaji)","ja","日本語 · カタカナ"),
    RUSSIAN("Русский · ЙЦУКЕН","ru","Русский"),
    GERMAN("Deutsch · QWERTZ","de","Deutsch"),
    FRENCH("Français · AZERTY","fr","Français"),
    SPANISH("Español · QWERTY","es","Español"),
    PORTUGUESE("Português · QWERTY","pt","Português"),
    ITALIAN("Italiano · QWERTY","it","Italiano"),
    DUTCH("Nederlands · QWERTY","nl","Nederlands"),
    TURKISH("Türkçe · Q","tr","Türkçe"),
    POLISH("Polski · QWERTY","pl","Polski"),
    UKRAINIAN("Українська · ЙЦУКЕН","uk","Українська"),
    GREEK("Ελληνικά","el","Ελληνικά"),
    ARABIC("العربية","ar","العربية"),
    HEBREW("עברית","he","עברית");

    val vietnamese get() = this==TELEX || this==VNI
    val supportsFlickWords get() = vietnamese || this==ENGLISH
    val kana get() = this==JAPANESE_HIRAGANA || this==JAPANESE_KATAKANA
    val spaceLabel get()=when(this) {
        TELEX,VNI->"dấu cách";ENGLISH->"space";CHINESE_PINYIN->"空格";JAPANESE_HIRAGANA,JAPANESE_KATAKANA->"空白"
        RUSSIAN->"пробел";GERMAN->"Leerzeichen";FRENCH->"espace";SPANISH->"espacio";PORTUGUESE->"espaço"
        ITALIAN->"spazio";DUTCH->"spatie";TURKISH->"boşluk";POLISH->"spacja";UKRAINIAN->"пробіл"
        GREEK->"διάστημα";ARABIC->"مسافة";HEBREW->"רווח"
    }
    val glideTag get() = when(this) { TELEX,VNI->"vi";ENGLISH->"en";RUSSIAN->"ru";GERMAN->"de";FRENCH->"fr";SPANISH->"es";PORTUGUESE->"pt";ITALIAN->"it";else->null }
    val letterRows get() = when(this) {
        RUSSIAN -> listOf("йцукенгшщзх","фывапролджэ","ячсмитьбю")
        UKRAINIAN -> listOf("йцукенгшщзх","фівапролджє","ячсмитьбю")
        GERMAN -> listOf("qwertzuiopü","asdfghjklöä","yxcvbnmß")
        FRENCH -> listOf("azertyuiop","qsdfghjklm","wxcvbn")
        TURKISH -> listOf("qwertyuıopğü","asdfghjklşi","zxcvbnmöç")
        GREEK -> listOf("ςερτυθιοπ","ασδφγηξκλ","ζχψωβνμ")
        ARABIC -> listOf("ضصثقفغعهخحج","شسيبلاتنمكط","ئءؤرﻻىةوزظ")
        HEBREW -> listOf("קראטוןםפ","שדגכעיחלךף","זסבהנמצתץ")
        else -> listOf("qwertyuiop","asdfghjkl","zxcvbnm")
    }
}

object EnabledLanguages {
    val defaults=listOf(InputLanguage.TELEX,InputLanguage.VNI,InputLanguage.ENGLISH)
    fun normalize(values: List<InputLanguage>) = values.distinct().ifEmpty { defaults }
    fun active(requested: InputLanguage,enabled: List<InputLanguage>) = requested.takeIf { it in enabled } ?: normalize(enabled).first()
    fun next(current: InputLanguage,enabled: List<InputLanguage>): InputLanguage {
        val list=normalize(enabled)
        return list[(list.indexOf(current).coerceAtLeast(0)+1)%list.size]
    }
}
