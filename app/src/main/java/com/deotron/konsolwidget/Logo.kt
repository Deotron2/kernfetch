package com.deotron.konsolwidget

/** Özgün ASCII robot logosu. Satırlar eşit genişlikte döner. */
class Logo(lines: List<String>, val color: Int) {
    val width = lines.maxOf { it.length }
    val lines = lines.map { it.padEnd(width) }
}

fun brandLogo(): Logo = Logo(
    listOf(
        "  ;,         ,;  ",
        "   ';,.---.,;'   ",
        "  ,'         ',  ",
        " /   O     O   \\ ",
        "|               |",
        "'---------------'",
        " |  |       |  | ",
        " '--'       '--' ",
    ),
    0xFF1CDC9A.toInt(),
)
