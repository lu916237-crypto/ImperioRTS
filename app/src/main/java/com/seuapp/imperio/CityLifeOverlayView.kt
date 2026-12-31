package com.seuapp.imperio

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class CityLifeOverlayView(context: Context, private val engine: EmpireEngine) : View(context) {

    private data class AgenteVivo(
        var xNorm: Float,
        var yNorm: Float,
        var destinoX: Float,
        var destinoY: Float,
        val tipo: String, // "ALDEAO_TRIGO", "ALDEAO_LENHA", "SOLDADO", "CAVALO", "INIMIGO"
        val velocidade: Float,
        var fasePasso: Float = Random.nextFloat() * 6.28f,
        var carregandoRecurso: Boolean = false,
        var olhandoDireita: Boolean = true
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

    // Pontos-chave ajustados exatamente sobre a paisagem
    private val pontoVilaCentro = Pair(0.46f, 0.49f)
    private val pontoTrigo = Pair(0.75f, 0.36f)
    private val pontoMadeira = Pair(0.60f, 0.67f)
    private val pontoFogueira1 = Pair(0.32f, 0.25f)
    private val pontoFogueira2 = Pair(0.24f, 0.75f)

    // Escala dos personagens (2.8x maior para combinar com as casas da foto)
    private val escalaFigura = 2.6f

    init {
        inicializarPopulacao()
    }

    private fun inicializarPopulacao() {
        agentes.clear()
        // Aldeões colhendo trigo
        repeat(4) {
            agentes.add(
                AgenteVivo(
                    xNorm = pontoVilaCentro.first + (Random.nextFloat() - 0.5f) * 0.08f,
                    yNorm = pontoVilaCentro.second + (Random.nextFloat() - 0.5f) * 0.08f,
                    destinoX = pontoTrigo.first + (Random.nextFloat() - 0.5f) * 0.08f,
                    destinoY = pontoTrigo.second + (Random.nextFloat() - 0.5f) * 0.08f,
                    tipo = "ALDEAO_TRIGO",
                    velocidade = 0.022f + Random.nextFloat() * 0.008f
                )
            )
        }
        // Lenhadores carregando madeira
        repeat(3) {
            agentes.add(
                AgenteVivo(
                    xNorm = pontoMadeira.first,
                    yNorm = pontoMadeira.second,
                    destinoX = pontoVilaCentro.first,
                    destinoY = pontoVilaCentro.second,
                    tipo = "ALDEAO_LENHA",
                    velocidade = 0.020f + Random.nextFloat() * 0.008f
                )
            )
        }
        sincronizarExercitoVisual()
        gerarPatrulhaInimigaBordas()
    }

    fun sincronizarExercitoVisual() {
        agentes.removeAll { it.tipo == "SOLDADO" || it.tipo == "CAVALO" }

        val totalInfantaria = (engine.estado.exercito[TipoTropa.LANCEIRO] ?: 0) +
                (engine.estado.exercito[TipoTropa.ARQUEIRO] ?: 0)
        val totalCavalaria = engine.estado.exercito[TipoTropa.CAVALEIRO] ?: 0

        val qtdSoldadosVisiveis = totalInfantaria.coerceIn(3, 12)
        val qtdCavalosVisiveis = totalCavalaria.coerceIn(2, 6)

        repeat(qtdSoldadosVisiveis) {
            agentes.add(
                AgenteVivo(
                    xNorm = 0.35f + Random.nextFloat() * 0.3f,
                    yNorm = 0.30f + Random.nextFloat() * 0.4f,
                    destinoX = 0.25f + Random.nextFloat() * 0.5f,
                    destinoY = 0.25f + Random.nextFloat() * 0.5f,
                    tipo = "SOLDADO",
                    velocidade = 0.028f
                )
            )
        }

        repeat(qtdCavalosVisiveis) {
            agentes.add(
                AgenteVivo(
                    xNorm = 0.25f + Random.nextFloat() * 0.45f,
                    yNorm = 0.35f + Random.nextFloat() * 0.35f,
                    destinoX = 0.20f + Random.nextFloat() * 0.6f,
                    destinoY = 0.20f + Random.nextFloat() * 0.6f,
                    tipo = "CAVALO",
                    velocidade = 0.052f
                )
            )
        }
    }

    // Cria batedores inimigos rondando as bordas externas do mapa para o jogador vigiar
    fun gerarPatrulhaInimigaBordas() {
        agentes.removeAll { it.tipo == "INIMIGO" }
        repeat(4) {
            val bordaX = if (Random.nextBoolean()) 0.06f else 0.94f
            val bordaY = 0.15f + Random.nextFloat() * 0.70f
            agentes.add(
                AgenteVivo(
                    xNorm = bordaX,
                    yNorm = bordaY,
                    destinoX = if (bordaX < 0.5f) 0.16f else 0.84f,
                    destinoY = 0.20f + Random.nextFloat() * 0.60f,
                    tipo = "INIMIGO",
                    velocidade = 0.024f
                )
            )
        }
    }

    // Faz um grupo inimigo avançar pela estrada principal em direção ao centro da vila
    fun dispararInvasaoVisual() {
        repeat(3) { i ->
            agentes.add(
                AgenteVivo(
                    xNorm = 0.88f + i * 0.03f,
                    yNorm = 0.12f + i * 0.04f,
                    destinoX = pontoVilaCentro.first,
                    destinoY = pontoVilaCentro.second,
                    tipo = "INIMIGO",
                    velocidade = 0.035f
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

        atualizarEDesenharFumacaFina(canvas, w, h, dt)
        atualizarEDesenharAgentes(canvas, w, h, dt)

        postInvalidateOnAnimation()
    }

    // Fumaça realista fina e transparente que não tampa a cidade
    private fun atualizarEDesenharFumacaFina(canvas: Canvas, w: Float, h: Float, dt: Float) {
        if (Random.nextFloat() < 0.12f && fumacas.size < 18) {
            val origem = if (Random.nextBoolean()) pontoFogueira1 else pontoFogueira2
            fumacas.add(
                ParticulaFumaca(
                    xNorm = origem.first + (Random.nextFloat() - 0.5f) * 0.005f,
                    yNorm = origem.second,
                    raio = 3f + Random.nextFloat() * 3f,
                    alpha = 42, // Bem transparente!
                    velY = -0.022f - Random.nextFloat() * 0.008f,
                    velX = 0.006f + Random.nextFloat() * 0.005f
                )
            )
        }

        val it = fumacas.iterator()
        while (it.hasNext()) {
            val f = it.next()
            f.xNorm += f.velX * dt
            f.yNorm += f.velY * dt
            f.raio += 5f * dt
            f.alpha = (f.alpha - (28f * dt).toInt()).coerceAtLeast(0)

            if (f.alpha <= 0) {
                it.remove()
            } else {
                paint.color = Color.argb(f.alpha, 230, 230, 235)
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

            if (dx != 0f) ag.olhandoDireita = dx > 0f

            if (dist < 0.015f) {
                when (ag.tipo) {
                    "ALDEAO_TRIGO" -> {
                        ag.carregandoRecurso = !ag.carregandoRecurso
                        val alvo = if (ag.carregandoRecurso) pontoVilaCentro else pontoTrigo
                        ag.destinoX = alvo.first + (Random.nextFloat() - 0.5f) * 0.07f
                        ag.destinoY = alvo.second + (Random.nextFloat() - 0.5f) * 0.07f
                    }
                    "ALDEAO_LENHA" -> {
                        ag.carregandoRecurso = !ag.carregandoRecurso
                        val alvo = if (ag.carregandoRecurso) pontoVilaCentro else pontoMadeira
                        ag.destinoX = alvo.first + (Random.nextFloat() - 0.5f) * 0.05f
                        ag.destinoY = alvo.second + (Random.nextFloat() - 0.5f) * 0.05f
                    }
                    "INIMIGO" -> {
                        // Inimigos rondam as bordas externas ameaçando a cidade
                        val ladoEsquerdo = ag.xNorm < 0.5f
                        ag.destinoX = if (ladoEsquerdo) (0.04f + Random.nextFloat() * 0.14f) else (0.82f + Random.nextFloat() * 0.14f)
                        ag.destinoY = 0.15f + Random.nextFloat() * 0.70f
                    }
                    else -> {
                        ag.destinoX = 0.20f + Random.nextFloat() * 0.60f
                        ag.destinoY = 0.22f + Random.nextFloat() * 0.56f
                    }
                }
            } else {
                ag.xNorm += (dx / dist) * ag.velocidade * dt
                ag.yNorm += (dy / dist) * ag.velocidade * dt
                ag.fasePasso += dt * (if (ag.tipo == "CAVALO") 16f else 11f)
            }

            desenharFiguraProporcional(canvas, ag, ag.xNorm * w, ag.yNorm * h)
        }
    }

    private fun desenharFiguraProporcional(canvas: Canvas, ag: AgenteVivo, px: Float, py: Float) {
        val s = escalaFigura
        val balanco = sin(ag.fasePasso) * 1.6f * s
        val passoPerna = cos(ag.fasePasso) * 2.5f * s
        val dir = if (ag.olhandoDireita) 1f else -1f

        // 1. Sombra realista no solo
        paint.color = Color.argb(120, 8, 10, 12)
        val largSombra = if (ag.tipo == "CAVALO") 13f * s else 6.5f * s
        canvas.drawOval(px - largSombra, py + 2f * s, px + largSombra, py + 6.5f * s, paint)

        when (ag.tipo) {
            "CAVALO" -> {
                paint.color = Color.parseColor("#382112")
                paint.strokeWidth = 2.2f * s
                canvas.drawLine(px - 6f * s, py - 2f * s, px - 6f * s + passoPerna, py + 4f * s, paint)
                canvas.drawLine(px + 6f * s, py - 2f * s, px + 6f * s - passoPerna, py + 4f * s, paint)

                paint.color = Color.parseColor("#54331D")
                canvas.drawOval(px - 10f * s, py - 10f * s + balanco * 0.4f, px + 10f * s, py - 1f * s + balanco * 0.4f, paint)
                canvas.drawCircle(px + 9f * s * dir, py - 12f * s + balanco * 0.6f, 4.2f * s, paint)

                paint.color = Color.parseColor("#1D4ED8")
                canvas.drawRect(px - 3.5f * s, py - 19f * s + balanco, px + 3.5f * s, py - 8f * s + balanco, paint)
                paint.color = Color.parseColor("#E2E8F0")
                canvas.drawCircle(px, py - 21.5f * s + balanco, 3.2f * s, paint)
                paint.color = Color.parseColor("#F59E0B")
                paint.strokeWidth = 1.6f * s
                canvas.drawLine(px + 2f * s * dir, py - 11f * s, px + 14f * s * dir, py - 28f * s + balanco, paint)
            }

            "SOLDADO", "INIMIGO" -> {
                val ehInimigo = ag.tipo == "INIMIGO"
                paint.color = Color.parseColor("#1E293B")
                paint.strokeWidth = 1.8f * s
                canvas.drawLine(px - 1.5f * s, py - 3f * s, px - 1.5f * s + passoPerna * 0.6f, py + 3.5f * s, paint)
                canvas.drawLine(px + 1.5f * s, py - 3f * s, px + 1.5f * s - passoPerna * 0.6f, py + 3.5f * s, paint)

                paint.color = if (ehInimigo) Color.parseColor("#991B1B") else Color.parseColor("#1E40AF")
                canvas.drawRect(px - 3.5f * s, py - 13f * s + balanco, px + 3.5f * s, py - 3f * s + balanco, paint)

                paint.color = if (ehInimigo) Color.parseColor("#475569") else Color.parseColor("#CBD5E1")
                canvas.drawCircle(px, py - 15.5f * s + balanco, 2.8f * s, paint)

                paint.color = if (ehInimigo) Color.parseColor("#DC2626") else Color.parseColor("#EAB308")
                canvas.drawCircle(px + 3f * s * dir, py - 8f * s + balanco, 3.2f * s, paint)
                paint.color = Color.parseColor("#E2E8F0")
                paint.strokeWidth = 1.4f * s
                canvas.drawLine(px - 3.5f * s * dir, py + 2f * s, px - 3.5f * s * dir, py - 21f * s + balanco, paint)
            }

            else -> {
                paint.color = Color.parseColor("#3F3222")
                paint.strokeWidth = 1.7f * s
                canvas.drawLine(px - 1.5f * s, py - 3f * s, px - 1.5f * s + passoPerna * 0.6f, py + 3.5f * s, paint)
                canvas.drawLine(px + 1.5f * s, py - 3f * s, px + 1.5f * s - passoPerna * 0.6f, py + 3.5f * s, paint)

                paint.color = if (ag.tipo == "ALDEAO_TRIGO") Color.parseColor("#785A3C") else Color.parseColor("#4D5E49")
                canvas.drawRect(px - 3.2f * s, py - 12f * s + balanco, px + 3.2f * s, py - 3f * s + balanco, paint)

                paint.color = Color.parseColor("#EAB308")
                canvas.drawCircle(px, py - 14.5f * s + balanco, 2.8f * s, paint)

                if (ag.carregandoRecurso) {
                    paint.color = if (ag.tipo == "ALDEAO_TRIGO") Color.parseColor("#FACC15") else Color.parseColor("#5C3A21")
                    canvas.drawRect(px - 5.5f * s, py - 15.5f * s + balanco, px + 5.5f * s, py - 11.5f * s + balanco, paint)
                }
            }
        }
    }
}
