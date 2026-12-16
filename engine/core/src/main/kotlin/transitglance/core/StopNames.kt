package transitglance.core

import java.text.Normalizer

/**
 * Сравнение имён остановок, общее для всех источников: без регистра, диакритики, пробелов и знаков.
 * «Gdansk Glowny» == «Gdańsk Główny», «Gdańska/ D.A.» == «Gdańska D.A.».
 */
object StopNames {
    fun normalize(name: String): String =
        Normalizer.normalize(name.lowercase().replace('ł', 'l'), Normalizer.Form.NFD)
            .filter { it in 'a'..'z' || it in '0'..'9' }

    fun same(first: String, second: String): Boolean = normalize(first) == normalize(second)
}
