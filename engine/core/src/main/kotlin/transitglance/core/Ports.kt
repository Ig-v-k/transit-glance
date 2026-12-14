package transitglance.core

import java.time.ZonedDateTime

/*
 * Порты ядра. Каждый механизм (модуль в mechanisms/) реализует ровно один порт.
 * Ядро не знает реализаций: их подключает engine:assembly по конфигу пользователя.
 */

/** Источник расписания (офлайн). */
interface TimetableSource {
    /** Поездки, которые источник умеет обслуживать, с координатами остановок, если они известны. */
    fun journeys(): List<Journey>

    /** Плановые отправления поездки в интервале [from, until]. */
    fun departures(journey: Journey, from: ZonedDateTime, until: ZonedDateTime): List<Departure>

    fun status(): TimetableStatus
}

/** Результат корректировки: изменённые отправления и проблемы (например, «нет сети»). */
data class AdjustResult(val departures: List<Departure>, val problems: List<Hint> = emptyList())

/** Корректировка отправлений: живые опоздания, ручная поправка и т. п. Вызываются цепочкой. */
interface DepartureAdjuster {
    val id: String
    fun adjust(departures: List<Departure>, context: GlanceContext): AdjustResult
}

/** Выбор поездок для показа «без нажатий»: обе, по времени суток, по GPS. */
interface JourneySelector {
    fun select(journeys: List<Journey>, context: GlanceContext): List<Journey>
}

/** Подсказки по готовому табло. */
interface HintProvider {
    fun hints(board: Board, context: GlanceContext): List<Hint>
}

/** Текущее местоположение, если доступно (GPS на телефоне, аргумент в консоли). */
fun interface LocationProvider {
    fun current(): GeoPoint?
}

/**
 * Сетевой доступ для механизмов (скачать расписание, живые данные).
 * Реализация подставляется снаружи: в тестах фейк, в приложениях HttpURLConnection.
 */
fun interface HttpGet {
    fun open(url: String, timeout: java.time.Duration): java.io.InputStream
}

/** Контекст одного «взгляда»: момент времени и местоположение. */
data class GlanceContext(val now: ZonedDateTime, val location: GeoPoint?)
