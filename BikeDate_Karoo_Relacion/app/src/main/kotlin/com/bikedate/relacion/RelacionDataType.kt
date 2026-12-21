package com.bikedate.relacion

import android.content.Context
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.Emitter
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataPoint
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.ShowCustomStreamState
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.ViewConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Relacion de la combinacion actual = dientes del plato / dientes del pinon.
 * Ej.: 40 x 20 -> 2.00
 *
 * Lee del Karoo el tipo SHIFTING_GEARS (campos *_GEAR_TEETH). Los dientes solo llegan
 * si estan configurados en los ajustes del sensor de cambio (AXS / Di2) del Karoo.
 */
class RelacionDataType(
    private val karooSystem: KarooSystemService,
    extension: String,
) : DataTypeImpl(extension, TYPE_ID) {

    /** Relacion actual, o null si no hay datos de dientes. */
    private fun relacionFlow(): Flow<Double?> =
        karooSystem.streamDataFlow(DataType.Type.SHIFTING_GEARS)
            .map { state ->
                if (state is StreamState.Streaming) {
                    val values = state.dataPoint.values
                    val plato = values[DataType.Field.SHIFTING_FRONT_GEAR_TEETH]
                    val pinon = values[DataType.Field.SHIFTING_REAR_GEAR_TEETH]
                    if (plato != null && pinon != null && plato > 0 && pinon > 0) plato / pinon else null
                } else {
                    null
                }
            }
            .distinctUntilChanged()

    // Valor numerico (por si otro campo o el FIT lo quieren usar)
    override fun startStream(emitter: Emitter<StreamState>) {
        val job = CoroutineScope(Dispatchers.IO).launch {
            relacionFlow().collect { r ->
                emitter.onNext(
                    if (r != null) {
                        StreamState.Streaming(DataPoint(dataTypeId, values = mapOf(DataType.Field.SINGLE to r)))
                    } else {
                        StreamState.NotAvailable
                    },
                )
            }
        }
        emitter.setCancellable { job.cancel() }
    }

    // Vista: el Karoo pinta el campo con su estilo normal; nosotros le damos el texto con 2 decimales
    override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
        val job = CoroutineScope(Dispatchers.IO).launch {
            relacionFlow().collect { r ->
                val texto = if (r != null) String.format(Locale.US, "%.2f", r) else "--"
                emitter.onNext(ShowCustomStreamState(texto, null))
            }
        }
        emitter.setCancellable { job.cancel() }
    }

    companion object {
        const val TYPE_ID = "relacion"
    }
}

/** Convierte el stream de un tipo de dato del Karoo en un Flow. */
fun KarooSystemService.streamDataFlow(dataTypeId: String): Flow<StreamState> {
    return callbackFlow {
        val listenerId = addConsumer(OnStreamState.StartStreaming(dataTypeId)) { event: OnStreamState ->
            trySendBlocking(event.state)
        }
        awaitClose {
            removeConsumer(listenerId)
        }
    }
}
