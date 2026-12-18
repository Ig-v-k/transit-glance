package transitglance.android

/**
 * Даёт ли Android виджету обновляться раз в минуту. Чистая логика без Android: тестируется на JVM.
 *
 * Будильник виджета (WidgetScheduler) подчиняется App Standby Buckets (Android 9+). Квоты на Android 12
 * (`adb shell dumpsys alarm`, standby_quota_*): ACTIVE 720 в час, WORKING_SET 10, FREQUENT 2, RARE 1,
 * RESTRICTED 1 в сутки. ACTIVE даётся на час после открытия приложения, виджет на экране корзину не поднимает:
 * поэтому «после входа в приложение виджет обновляется каждую минуту, а потом перестаёт».
 * Приложение без оптимизации батареи — корзина EXEMPTED, квот нет. Подробно: ADR 0006.
 */
enum class BackgroundState {
    /** Оптимизация батареи снята: каждую минуту всегда (при включённом экране). */
    UNLIMITED,
    /** Приложение недавно открыто: каждую минуту, но примерно через час без открытия — реже. */
    ACTIVE_FOR_NOW,
    /** Android уже замедлил: раз в несколько минут, до 30 (страховка updatePeriodMillis). */
    THROTTLED,
    /** Пользователь выбрал «Батарея: ограничено»: виджет почти не обновляется. */
    RESTRICTED,
}

object BackgroundPolicy {
    /** Значения UsageStatsManager.STANDBY_BUCKET_* (константы Android, не меняются). */
    const val BUCKET_ACTIVE = 10
    const val BUCKET_RESTRICTED = 45

    /**
     * [standbyBucket] = null: Android до 9, корзин нет. [backgroundRestricted] = ActivityManager.isBackgroundRestricted:
     * «Батарея: ограничено» в настройках приложения, будильники не срабатывают вовсе (сильнее любой корзины).
     */
    fun state(ignoresBatteryOptimizations: Boolean, standbyBucket: Int?, backgroundRestricted: Boolean = false): BackgroundState = when {
        backgroundRestricted -> BackgroundState.RESTRICTED
        ignoresBatteryOptimizations || standbyBucket == null -> BackgroundState.UNLIMITED
        standbyBucket >= BUCKET_RESTRICTED -> BackgroundState.RESTRICTED
        standbyBucket <= BUCKET_ACTIVE -> BackgroundState.ACTIVE_FOR_NOW
        else -> BackgroundState.THROTTLED
    }
}
