package com.bikedate.relacion

/**
 * Dientes de reserva, por si el Karoo no los pasa a la extension.
 * Bici: Factor AXS (Karoo: 38T, cassette 10-36T, 12 velocidades).
 */
object Cfg {
    /** Plato (monoplato) */
    const val PLATO = 38

    /** Cassette 10-36 de 12 velocidades, del pinon pequeno al grande */
    val CASSETTE = intArrayOf(10, 11, 12, 13, 15, 17, 19, 21, 24, 28, 32, 36)

    /** true si la marcha trasera 1 es el pinon GRANDE (36); false si es el pequeno (10) */
    const val MARCHA1_ES_GRANDE = true
}
