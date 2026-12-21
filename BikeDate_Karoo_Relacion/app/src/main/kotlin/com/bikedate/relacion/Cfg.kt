package com.bikedate.relacion

/**
 * Dientes de cada bici, por si el Karoo no los pasa a la extension.
 * Cassettes del pinon PEQUENO al GRANDE; platos del PEQUENO al GRANDE.
 */
object Cfg {

    data class Bici(
        val nombre: String,
        val platos: IntArray,
        val cassette: IntArray,
        /** palabras que, si aparecen en el nombre del perfil del Karoo, eligen esta bici */
        val claves: List<String>,
        /** tipo de actividad del perfil del Karoo (RIDE, GRAVEL, MOUNTAIN_BIKE...) */
        val tipo: String,
    )

    val BICIS = listOf(
        Bici(
            "Pulse", intArrayOf(35, 48),
            intArrayOf(10, 11, 12, 13, 14, 15, 17, 19, 21, 24, 28, 33),   // SRAM 10-33, 12 v.
            listOf("pulse", "carretera", "road"), "RIDE",
        ),
        Bici(
            "Factor", intArrayOf(38),
            intArrayOf(10, 11, 12, 13, 15, 17, 19, 21, 24, 28, 32, 36),   // SRAM 10-36, 12 v.
            listOf("factor", "gravel"), "GRAVEL",
        ),
        Bici(
            "Alma", intArrayOf(36),
            intArrayOf(10, 12, 14, 16, 18, 21, 24, 28, 32, 36, 42, 50),   // SRAM Eagle 10-50, 12 v.
            listOf("alma", "mtb", "montana", "btt"), "MOUNTAIN_BIKE",
        ),
    )

    /** true si la marcha trasera 1 es el pinon GRANDE; false si es el pequeno */
    const val MARCHA1_ES_GRANDE = true

    /** true si la marcha delantera 1 es el plato PEQUENO */
    const val PLATO1_ES_PEQUENO = true
}
