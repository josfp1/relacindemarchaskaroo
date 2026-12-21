package com.bikedate.relacion

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.extension.KarooExtension

/**
 * Extension "Bike Date" para Karoo. De momento un solo campo: Relacion.
 * El id "bikedate" debe coincidir con extension_info.xml (sin puntos).
 */
class RelacionExtension : KarooExtension("bikedate", "1.0") {

    private lateinit var karooSystem: KarooSystemService

    override val types: List<DataTypeImpl> by lazy {
        listOf(
            RelacionDataType(karooSystem, extension),
        )
    }

    override fun onCreate() {
        super.onCreate()
        karooSystem = KarooSystemService(applicationContext)
        karooSystem.connect()
    }

    override fun onDestroy() {
        karooSystem.disconnect()
        super.onDestroy()
    }
}
