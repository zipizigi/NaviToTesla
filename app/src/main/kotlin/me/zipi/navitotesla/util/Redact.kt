package me.zipi.navitotesla.util

private val LONG_DIGITS = Regex("\\d{5,}")

/** Crashlytics 로 나가는 문자열용. 차량 ID 같은 긴 숫자열 마스킹. */
internal fun String.maskLongDigits(): String = replace(LONG_DIGITS, "*")
