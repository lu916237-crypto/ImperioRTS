package com.seuapp.imperio

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class CityLifeOverlayView(context: Context, private val engine: EmpireEngine) : View(context) {

    private data class AgenteVivo(
        var xNorm: Float,
        var yNorm: Float,
        var destinoX: Float,
        var destinoY: Float,
        val tipo: String,
        val velocidade: Float,
        var fasePasso: Float = Random.nextFloat() * 6.28f,
        var carregandoRecurso: Boolean = false
    )

    private data class ParticulaFumaca(
        var xNorm: Float,
        var yNorm: Float,
        var raio: Float,
        var alpha: Int,
        val velY: Float,
        val velX: Float
    )

    private val agentes = mutableListOf<AgenteVivo>()
    private val fumacas = mutableListOf<ParticulaFumaca>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var ultimoTempo = System.nanoTime()

    private val pontoVilaCentro = Pair(0.45f, 0.48f)
    private val pontoTrigo = Pair(0.76f, 0.34f)
    private val pontoMadeira = Pair(0.62f, 0.68f)
    private val pontoFogueira1 = Pair(0.31f, 0.25f)
    private val pontoFogueira2 = Pair(0.24f, 0.74f)

    init {
        inicializarPopulacao()
    }

    private fun inicializarPopulacao() {
        agentes.clear()
        repeat(4) {
            agentes.add(
                AgenteVivo(
                    xNorm = pontoVilaCentro.first + Random.nextFloat() * 0.1f,
                    yNorm = pontoVilaCentro.second + Random.nextFloat() * 0.1f,
                    destinoX = pontoTrigo.first + (Random.nextFloat() - 0.5f) * 0.12f,
                    destinoY = pontoTrigo.second + (Random.nextFloat() - 0.5f) * 0.10f,
                    tipo = "ALDEAO_TRIGO",
                    velocidade = 0.028f + Random.nextFloat() * 0.01f
                )
            )
        }
        repeat(3) {
            agentes.add(
                AgenteVivo(
                    xNorm = pontoMadeira.first,
                    yNorm = pontoMadeira.second,
                    destinoX = pontoVilaCentro.first,
                    destinoY = pontoVilaCentro.second,
                    tipo = "ALDEAO_LENHA",
                    velocidade = 0.025f + Random.nextFloat() * 0.01f
                )
            )
        }
        sincronizarExercitoVisual()
    }

    fun sincronizarExercitoVisual() {
        agentes.removeAll { it.tipo == "SOLDADO" || it.tipo == "CAVALO" }

        val totalInfantaria = (engine.estado.exercito[TipoTropa.LANCEIRO] ?: 0) +
                (engine.estado.exercito[TipoTropa.ARQUEIRO] ?: 0)
        val totalCavalaria = engine.estado.exercito[TipoTropa.CAVALEIRO] ?: 0

        val qtdSoldadosVisiveis = totalInfantaria.coerceIn(2, 14)
        val qtdCavalosVisiveis = totalCavalaria.coerceIn(1, 8)

        repeat(qtdSoldadosVisiveis) {
            agentes.add(
                AgenteVivo(
                    xNorm = 0.35f + Random.nextFloat() * 0.3f,
                    yNorm = 0.30f + Random.nextFloat() * 0.4f,
                    destinoX = 0.25f + Random.nextFloat() * 0.5f,
                    destinoY = 0.25f + Random.nextFloat() * 0.5f,
                    tipo = "SOLDADO",
                    velocidade = 0.035f
                )
            )
        }

        repeat(qtdCavalosVisiveis) {
            agentes.add(
                AgenteVivo(
                    xNorm = 0.20f + Random.nextFloat() * 0.5f,
                    yNorm = 0.40f + Random.nextFloat() * 0.3f,
                    destinoX = 0.20f + Random.nextFloat() * 0.6f,
                    destinoY = 0.20f + Random.nextFloat() * 0.6f,
                    tipo = "CAVALO",
                    velocidade = 0.065f
                )
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val agora = System.nanoTime()
        val dt = ((agora - ultimoTempo) / 1_000_000_000.0f).coerceIn(0.001f, 0.05f)
        ultimoTempo = agora

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        atualizarEDesenharFumaca(canvas, w, h, dt)
        atualizarEDesenharAgentes(canvas, w, h, dt)

        postInvalidateOnAnimation()
    }

    private fun atualizarEDesenharFumaca(canvas: Canvas, w: Float, h: Float, dt: Float) {
        if (Random.nextFloat() < 0.25f) {
            val origem = if (Random.nextBoolean()) pontoFogueira1 else pontoFogueira2
            fumacas.add(
                ParticulaFumaca(
                    xNorm = origem.first + (Random.nextFloat() - 0.5f) * 0.01f,
                    yNorm = origem.second,
                    raio = 6f + Random.nextFloat() * 6f,
                    alpha = 110,
                    velY = -0.035f - Random.nextFloat() * 0.015f,
                    velX = 0.012f + Random.nextFloat() * 0.01f
                )
            )
        }

        val it = fumacas.iterator()
        while (it.hasNext()) {
            val f = it.next()
            f.xNorm += f.velX * dt
            f.yNorm += f.velY * dt
            f.raio += 14f * dt
            f.alpha = (f.alpha - (45f * dt).toInt()).coerceAtLeast(0)

            if (f.alpha <= 0) {
                it.remove()
            } else {
                paint.color = Color.argb(f.alpha, 225, 225, 230)
                canvas.drawCircle(f.xNorm * w, f.yNorm * h, f.raio, paint)
            }
        }
    }

    private fun atualizarEDesenharAgentes(canvas: Canvas, w: Float, h: Float, dt: Float) {
        agentes.sortBy { it.yNorm }

        for (ag in agentes) {
            val dx = ag.destinoX - ag.xNorm
            val dy = ag.destinoY - ag.yNorm
            val dist = hypot(dx, dy)

            if (dist < 0.015f) {
                when (ag.tipo) {
                    "ALDEAO_TRIGO" -> {
                        ag.carregandoRecurso = !ag.carregandoRecurso
                        val alvo = if (ag.carregandoRecurso) pontoVilaCentro else pontoTrigo
                        ag.destinoX = alvo.first + (Random.nextFloat() - 0.5f) * 0.08f
                        ag.destinoY = alvo.second + (Random.nextFloat() - 0.5f) * 0.08f
                    }
                    "ALDEAO_LENHA" -> {
                        ag.carregandoRecurso = !ag.carregandoRecurso
                        val alvo = if (ag.carregandoRecurso) pontoVilaCentro else pontoMadeira
                        ag.destinoX = alvo.first + (Random.nextFloat() - 0.5f) * 0.06f
                        ag.destinoY = alvo.second + (Random.nextFloat() - 0.5f) * 0.06f
                    }
                    else -> {
                        ag.destinoX = 0.18f + Random.nextFloat() * 0.64f
                        ag.destinoY = 0.22f + Random.nextFloat() * 0.56f
                    }
                }
            } else {
                ag.xNorm += (dx / dist) * ag.velocidade * dt
                ag.yNorm += (dy / dist) * ag.velocidade * dt
                ag.fasePasso += dt * (if (ag.tipo == "CAVALO") 18f else 12f)
            }

            desenharFiguraRealista(canvas, ag, ag.xNorm * w, ag.yNorm * h)
        }
    }

    private fun desenharFiguraRealista(canvas: Canvas, ag: AgenteVivo, px: Float, py: Float) {
        val balanco = sin(ag.fasePasso) * 2.2f

        paint.color = Color.argb(115, 10, 12, 15)
        val larguraSombra = if (ag.tipo == "CAVALO") 18f else 10f
        canvas.drawOval(px - larguraSombra, py + 4f, px + larguraSombra, py + 11f, paint)

        when (ag.tipo) {
            "CAVALO" -> {
                paint.color = Color.parseColor("#4A2E1B")
                canvas.drawOval(px - 14f, py - 12f + balanco * 0.5f, px + 14f, py + 2f + balanco * 0.5f, paint)
                canvas.drawCircle(px + 12f, py - 14f + balanco, 5.5f, paint)
                paint.color = Color.parseColor("#8B1E1E")
                canvas.drawRect(px - 5f, py - 24f + balanco, px + 4f, py - 10f + balanco, paint)
                paint.color = Color.parseColor("#D0D7DE")
                canvas.drawCircle(px, py - 27f + balanco, 4.2f, paint)
                paint.color = Color.parseColor("#C5A059")
                paint.strokeWidth = 2.2f
                canvas.drawLine(px + 4f, py - 14f, px + 16f, py - 36f + balanco, paint)
            }
            "SOLDADO" -> {
                paint.color = Color.parseColor("#2B3A4A")
                canvas.drawRect(px - 4.5f, py - 16f + balanco, px + 4.5f, py - 2f + balanco, paint)
                paint.color = Color.parseColor("#9E2A2B")
                canvas.drawRect(px - 5.5f, py - 15f + balanco, px - 1f, py - 4f + balanco, paint)
                paint.color = Color.parseColor("#B8C0C8")
                canvas.drawCircle(px, py - 19f + balanco, 3.8f, paint)
                paint.color = Color.parseColor("#C5A059")
                canvas.drawCircle(px + 4f, py - 10f + balanco, 4.2f, paint)
                paint.strokeWidth = 2f
                canvas.drawLine(px - 5f, py - 2f, px - 5f, py - 26f + balanco, paint)
            }
            else -> {
                paint.color = if (ag.tipo == "ALDEAO_TRIGO") Color.parseColor("#6B5B45") else Color.parseColor("#4F5D4E")
                canvas.drawRect(px - 4f, py - 14f + balanco, px + 4f, py - 1f + balanco, paint)
                paint.color = Color.parseColor("#D4A359")
                canvas.drawCircle(px, py - 17f + balanco, 3.8f, paint)

                if (ag.carregandoRecurso) {
                    paint.color = if (ag.tipo == "ALDEAO_TRIGO") Color.parseColor("#F2C14E") else Color.parseColor("#5C3A21")
                    canvas.drawRect(px - 7f, py - 18f + balanco, px + 7f, py - 13f + balanco, paint)
                }
            }
        }
    }
}
