package com.bikedate.relacion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.widget.RemoteViews
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.Emitter
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.ActiveRideProfile
import io.hammerhead.karooext.models.DataPoint
import io.hammerhead.karooext.models.KarooEvent
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Relacion de la combinacion actual = dientes del plato / dientes del pinon (ej. 40 x 20 -> 2.00).
 *
 * Lee del Karoo los tipos SHIFTING_FRONT_GEAR y SHIFTING_REAR_GEAR (campos *_GEAR_TEETH).
 * El campo se dibuja como imagen (igual que Carbos) y muestra debajo lo que llega del cambio:
 *   "40 x 20"            -> dientes conocidos
 *   "D2 / T5 sin dientes" -> el Karoo sabe la marcha pero no los dientes
 *   "sin datos del cambio" -> no llega nada
 */
class RelacionDataType(
    private val karooSystem: KarooSystemService,
    extension: String,
) : DataTypeImpl(extension, TYPE_ID) {

    /** Lo que sabemos de un cambio (delantero o trasero) */
    data class Lado(val marcha: Int? = null, val dientes: Int? = null, val max: Int? = null) {
        /** Junta dos lecturas: lo que falte en una se toma de la otra */
        fun con(o: Lado) = Lado(marcha ?: o.marcha, dientes ?: o.dientes, max ?: o.max)
    }

    data class Lectura(val plato: Lado, val pinon: Lado, val perfil: String = "", val tipo: String = "") {

        /** Bici de Cfg que encaja con lo que llega (doble plato, n. de pinones y perfil del Karoo) */
        val bici: Cfg.Bici?
            get() {
                // 1) el nombre del perfil del Karoo manda (road/gravel/mtgrv...)
                val nombre = perfil.trim().lowercase()
                if (nombre.isNotEmpty()) {
                    Cfg.BICIS.firstOrNull { b -> b.claves.any { nombre == it } }?.let { return it }
                    Cfg.BICIS.firstOrNull { b -> b.claves.any { nombre.contains(it) } }?.let { return it }
                }
                // 2) si no, por lo que llega: doble plato solo si el Karoo dice 2 platos o marcha 2
                val doble = (plato.max ?: 0) >= 2 || (plato.marcha ?: 0) >= 2
                var c = Cfg.BICIS.filter { if (doble) it.platos.size >= 2 else it.platos.size == 1 }
                pinon.max?.let { n -> c.filter { it.cassette.size == n }.takeIf { it.isNotEmpty() }?.let { c = it } }
                if (c.isEmpty()) c = Cfg.BICIS
                c.firstOrNull { it.tipo.equals(tipo, ignoreCase = true) }?.let { return it }
                return c.first()
            }

        private fun l2(x: Int?) = x ?: 0

        val platoDientes: Int?
            get() {
                plato.dientes?.let { return it }
                val b = bici ?: return null
                if (b.platos.size == 1) return b.platos[0]
                val m = plato.marcha ?: return null
                val n = b.platos.size
                if (m < 1 || m > n) return null
                return if (Cfg.PLATO1_ES_PEQUENO) b.platos[m - 1] else b.platos[n - m]
            }

        val pinonDientes: Int?
            get() {
                pinon.dientes?.let { return it }
                val b = bici ?: return null
                val m = pinon.marcha ?: return null
                val n = b.cassette.size
                if (m < 1 || m > n) return null
                return if (Cfg.MARCHA1_ES_GRANDE) b.cassette[n - m] else b.cassette[m - 1]
            }

        val desdeCfg: Boolean get() = plato.dientes == null || pinon.dientes == null

        val relacion: Double?
            get() {
                val p = platoDientes
                val q = pinonDientes
                return if (p != null && q != null && p > 0 && q > 0) p.toDouble() / q else null
            }
    }

    private fun lado(state: StreamState, campoMarcha: String, campoDientes: String, campoMax: String): Lado {
        if (state !is StreamState.Streaming) return Lado()
        val v = state.dataPoint.values
        return Lado(
            v[campoMarcha]?.toInt(),
            v[campoDientes]?.toInt()?.takeIf { it > 0 },
            v[campoMax]?.toInt()?.takeIf { it > 0 },
        )
    }

    private fun platoDe(st: StreamState) = lado(
        st, DataType.Field.SHIFTING_FRONT_GEAR, DataType.Field.SHIFTING_FRONT_GEAR_TEETH, DataType.Field.SHIFTING_FRONT_GEAR_MAX,
    )

    private fun pinonDe(st: StreamState) = lado(
        st, DataType.Field.SHIFTING_REAR_GEAR, DataType.Field.SHIFTING_REAR_GEAR_TEETH, DataType.Field.SHIFTING_REAR_GEAR_MAX,
    )

    // Se escuchan los tres tipos de cambio del Karoo y se junta lo que llegue de cada uno
    private fun lecturaFlow(): Flow<Lectura> {
        val todo = karooSystem.streamDataFlow(DataType.Type.SHIFTING_GEARS)
            .onStart { emit(StreamState.Idle) }
        val delante = karooSystem.streamDataFlow(DataType.Type.SHIFTING_FRONT_GEAR)
            .onStart { emit(StreamState.Idle) }
        val detras = karooSystem.streamDataFlow(DataType.Type.SHIFTING_REAR_GEAR)
            .onStart { emit(StreamState.Idle) }
        val perfil = karooSystem.consumerFlow<ActiveRideProfile>()
            .map { Pair(it.profile.name, it.profile.defaultActivityType) }
            .onStart { emit(Pair("", "")) }
        return combine(todo, delante, detras, perfil) { g, d, t, pf ->
            Lectura(platoDe(d).con(platoDe(g)), pinonDe(t).con(pinonDe(g)), pf.first, pf.second)
        }.distinctUntilChanged()
    }

    // Valor numerico (por si se quiere usar en otro sitio)
    override fun startStream(emitter: Emitter<StreamState>) {
        val job = CoroutineScope(Dispatchers.IO).launch {
            lecturaFlow().collect { l ->
                val r = l.relacion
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

    override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
        emitter.onNext(UpdateGraphicConfig(showHeader = false))
        val w = config.viewSize.first.coerceAtLeast(50)
        val h = config.viewSize.second.coerceAtLeast(50)
        Temas.cargar(context)
        val job = CoroutineScope(Dispatchers.IO).launch {
            val flujo = if (config.preview) {
                kotlinx.coroutines.flow.flowOf(Lectura(Lado(2, 40), Lado(5, 20)))
            } else {
                lecturaFlow()
            }
            flujo.collect { l ->
                val rv = RemoteViews(context.packageName, R.layout.relacion_view)
                // modo dia / noche del Karoo
                synchronized(this@RelacionDataType) {
                    tema = Temas.de(context)
                    rv.setImageViewBitmap(R.id.imagen, dibujar(w, h, l))
                }
                emitter.updateView(rv)
            }
        }
        emitter.setCancellable { job.cancel() }
    }

    @Volatile private var tema = Temas.DIA

    private fun texto(tam: Float, negrita: Boolean = true, color: Int = tema.texto) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = tam
        textAlign = Paint.Align.CENTER
        typeface = if (negrita) Temas.negrita() else Temas.media()
    }

    private fun dibujar(w: Int, h: Int, l: Lectura): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        // esquinas redondeadas como los campos nativos del Karoo
        c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 14f, 14f, Path.Direction.CW) })
        c.drawColor(tema.fondo)
        val cx = w / 2f

        // titulo como los campos nativos: mismo tamano y color del texto (blanco de noche, negro de dia)
        val etiqueta = texto(h * 0.20f, color = tema.texto)
        while (etiqueta.measureText("RELACION") > w * 0.9f && etiqueta.textSize > 8f) etiqueta.textSize -= 1f
        c.drawText("RELACION", cx, h * 0.22f, etiqueta)

        val r = l.relacion
        val valor = if (r != null) String.format(Locale.US, "%.2f", r) else "--"
        val grande = texto(h * 0.42f)
        // que quepa a lo ancho
        while (grande.measureText("8.88") > w * 0.9f && grande.textSize > 10f) grande.textSize -= 2f
        c.drawText(valor, cx, h * 0.66f, grande)

        val pd = l.platoDientes
        val qd = l.pinonDientes
        val detalle = when {
            pd != null && qd != null ->
                "$pd x $qd" + if (l.desdeCfg) "  ${l.bici?.nombre ?: "?"}" else "  (Karoo)"
            l.plato.marcha != null || l.pinon.marcha != null ->
                "D${l.plato.marcha ?: "-"}/${l.plato.max ?: "?"} T${l.pinon.marcha ?: "-"}/${l.pinon.max ?: "?"} sin dientes"
            else -> "sin datos del cambio"
        }
        val peque = texto(h * 0.12f, negrita = false, color = tema.etiqueta)
        while (peque.measureText(detalle) > w * 0.95f && peque.textSize > 8f) peque.textSize -= 1f
        c.drawText(detalle, cx, h * 0.92f, peque)
        Temas.borde(c, RectF(0f, 0f, w.toFloat(), h.toFloat()), 14f, tema)
        return bmp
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

inline fun <reified T : KarooEvent> KarooSystemService.consumerFlow(): Flow<T> = callbackFlow {
    val listenerId = addConsumer<T> { trySend(it) }
    awaitClose { removeConsumer(listenerId) }
}
