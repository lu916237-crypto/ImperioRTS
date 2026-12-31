package com.seuapp.imperio

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class CityLifeOverlayView(context: Context, private val engine: EmpireEngine) : View(context) {

    data class PontoMapa(
        val id: String,
        val titulo: String,
        val tipo: String, // "OURO", "PEDRA", "MADEIRA", "INIMIGO"
        val xNorm: Float,
        val yNorm: Float,
        var quantidade: Int
    )

    private data class AgenteVivo(
        var xNorm: Float,
        var yNorm: Float,
        var rotaAtual: List<Pair<Float, Float>>,
        var indicePonto: Int,
        var indoParaDestino: Boolean,
        val tipo: String, // "ALDEAO_TRIGO", "ALDEAO_LENHA", "SOLDADO", "ARQUEIRO", "CAVALO", "INIMIGO"
        val velocidade: Float,
        var fasePasso: Float = Random.nextFloat() * 6.28f,
        var olhandoDireita: Boolean = true,
        var hpCombate: Int = 100
    )

    private data class ParticulaEfeito(
        var xNorm: Float,
        var yNorm: Float,
        var raio: Float,
        var alpha: Int,
        val velY: Float,
        val velX: Float,
        val cor: Int,
        val cresce: Boolean
    )

    private val agentes = mutableListOf<AgenteVivo>()
    private val particulas = mutableListOf<ParticulaEfeito>()
    private val pontosExploracao = mutableListOf<PontoMapa>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var ultimoTempo = System.nanoTime()

    private val spritesRecortados = mutableMapOf<String, Bitmap?>()

    // Rotas internas da vila (centro do mapa grande: 0.35 a 0.65)
    private val rotaColheitaTrigo = listOf(
        Pair(0.48f, 0.49f),
        Pair(0.51f, 0.44f),
        Pair(0.56f, 0.42f),
        Pair(0.61f, 0.41f)
    )

    private val rotaSerrariaMadeira = listOf(
        Pair(0.48f, 0.49f),
        Pair(0.50f, 0.54f),
        Pair(0.54f, 0.58f)
    )

    private val rotaPatrulhaCidade = listOf(
        Pair(0.44f, 0.36f),
        Pair(0.48f, 0.42f),
        Pair(0.48f, 0.50f),
        Pair(0.50f, 0.58f),
        Pair(0.52f, 0.64f)
    )

    private val rotaPatrulhaCavalaria = listOf(
        Pair(0.36f, 0.48f),
        Pair(0.44f, 0.35f),
        Pair(0.62f, 0.38f),
        Pair(0.64f, 0.58f),
        Pair(0.45f, 0.64f)
    )

    private val rotaInvasaoInimiga = listOf(
        Pair(0.88f, 0.48f),
        Pair(0.75f, 0.48f),
        Pair(0.62f, 0.45f),
        Pair(0.52f, 0.48f)
    )

    init {
        carregarSpritesReais()
        inicializarPontosMapaGrande()
        inicializarPopulacao()
    }

    private fun inicializarPontosMapaGrande() {
        pontosExploracao.clear()
        // Recursos e inimigos espalhados pelo mapa grande ao redor da cidade
        pontosExploracao.add(PontoMapa("ouro_1", "Veio de Ouro Norte", "OURO", 0.28f, 0.22f, 450))
        pontosExploracao.add(PontoMapa("ouro_2", "Mina Dourada Leste", "OURO", 0.78f, 0.28f, 600))
        pontosExploracao.add(PontoMapa("pedra_1", "Pedreira das Colinas", "PEDRA", 0.22f, 0.68f, 500))
        pontosExploracao.add(PontoMapa("mad_1", "Floresta Densa Sul", "MADEIRA", 0.72f, 0.78f, 700))
        pontosExploracao.add(PontoMapa("ini_1", "Acampamento Saqueador", "INIMIGO", 0.85f, 0.48f, 300))
        pontosExploracao.add(PontoMapa("ini_2", "Guarnição Rebelde Oeste", "INIMIGO", 0.16f, 0.42f, 400))
    }

    private fun carregarSpritesReais() {
        val mapaNomes = mapOf(
            "ALDEAO_TRIGO" to "sprite_aldeao",
            "ALDEAO_LENHA" to "sprite_aldeao",
            "SOLDADO" to "sprite_soldado",
            "ARQUEIRO" to "sprite_arqueiro",
            "CAVALO" to "sprite_cavaleiro",
            "INIMIGO" to "sprite_inimigo"
        )

        for ((tipo, resName) in mapaNomes) {
            val resId = context.resources.getIdentifier(resName, "drawable", context.packageName)
            if (resId != 0) {
                val original = BitmapFactory.decodeResource(context.resources, resId)
                if (original != null) {
                    val tamanhoAlvo = if (tipo == "CAVALO") 130 else 100
                    val escalado = Bitmap.createScaledBitmap(original, tamanhoAlvo, tamanhoAlvo, true)
                    spritesRecortados[tipo] = removerFundoBranco(escalado)
                }
            } else {
                spritesRecortados[tipo] = null
            }
        }
    }

    private fun removerFundoBranco(bmp: Bitmap): Bitmap {
        val w = bmp.width
        val h = bmp.height
        val resultado = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val c = pixels[i]
            if (Color.red(c) > 230 && Color.green(c) > 230 && Color.blue(c) > 230) {
                pixels[i] = Color.TRANSPARENT
            }
        }
        resultado.setPixels(pixels, 0, w, 0, 0, w, h)
        return resultado
    }

    private fun inicializarPopulacao() {
        agentes.clear()
        repeat(3) { i ->
            val idx = i % rotaColheitaTrigo.size
            agentes.add(
                AgenteVivo(
                    xNorm = rotaColheitaTrigo[idx].first,
                    yNorm = rotaColheitaTrigo[idx].second,
                    rotaAtual = rotaColheitaTrigo,
                    indicePonto = idx,
                    indoParaDestino = true,
                    tipo = "ALDEAO_TRIGO",
                    velocidade = 0.014f
                )
            )
        }
        repeat(2) { i ->
            val idx = i % rotaSerrariaMadeira.size
            agentes.add(
                AgenteVivo(
                    xNorm = rotaSerrariaMadeira[idx].first,
                    yNorm = rotaSerrariaMadeira[idx].second,
                    rotaAtual = rotaSerrariaMadeira,
                    indicePonto = idx,
                    indoParaDestino = true,
                    tipo = "ALDEAO_LENHA",
                    velocidade = 0.013f
                )
            )
        }
        sincronizarExercitoVisual()
    }

    fun sincronizarExercitoVisual() {
        agentes.removeAll { it.tipo == "SOLDADO" || it.tipo == "ARQUEIRO" || it.tipo == "CAVALO" }

        val qtdSoldados = (engine.estado.exercito[TipoTropa.LANCEIRO] ?: 0).coerceIn(3, 8)
        val qtdArqueiros = (engine.estado.exercito[TipoTropa.ARQUEIRO] ?: 0).coerceIn(2, 6)
        val qtdCavalos = (engine.estado.exercito[TipoTropa.CAVALEIRO] ?: 0).coerceIn(2, 5)

        repeat(qtdSoldados) { i ->
            val idx = i % rotaPatrulhaCidade.size
            agentes.add(
                AgenteVivo(
                    xNorm = rotaPatrulhaCidade[idx].first,
                    yNorm = rotaPatrulhaCidade[idx].second,
                    rotaAtual = rotaPatrulhaCidade,
                    indicePonto = idx,
                    indoParaDestino = (i % 2 == 0),
                    tipo = "SOLDADO",
                    velocidade = 0.016f
                )
            )
        }
        repeat(qtdArqueiros) { i ->
            val idx = i % rotaPatrulhaCidade.size
            agentes.add(
                AgenteVivo(
                    xNorm = rotaPatrulhaCidade[idx].first,
                    yNorm = rotaPatrulhaCidade[idx].second,
                    rotaAtual = rotaPatrulhaCidade,
                    indicePonto = idx,
                    indoParaDestino = true,
                    tipo = "ARQUEIRO",
                    velocidade = 0.015f
                )
            )
        }
        repeat(qtdCavalos) { i ->
            val idx = i % rotaPatrulhaCavalaria.size
            agentes.add(
                AgenteVivo(
                    xNorm = rotaPatrulhaCavalaria[idx].first,
                    yNorm = rotaPatrulhaCavalaria[idx].second,
                    rotaAtual = rotaPatrulhaCavalaria,
                    indicePonto = idx,
                    indoParaDestino = true,
                    tipo = "CAVALO",
                    velocidade = 0.026f
                )
            )
        }
    }

    fun enviarExpedicaoParaPonto(ponto: PontoMapa) {
        val rotaExpedicao = listOf(Pair(0.50f, 0.50f), Pair(ponto.xNorm, ponto.yNorm))
        val tipoAgente = if (ponto.tipo == "INIMIGO") "CAVALO" else "ALDEAO_TRIGO"
        repeat(2) {
            agentes.add(
                AgenteVivo(
                    xNorm = 0.50f + (Random.nextFloat() - 0.5f) * 0.02f,
                    yNorm = 0.50f + (Random.nextFloat() - 0.5f) * 0.02f,
                    rotaAtual = rotaExpedicao,
                    indicePonto = 0,
                    indoParaDestino = true,
                    tipo = tipoAgente,
                    velocidade = 0.032f
                )
            )
        }
    }

    fun verificarToqueNoMapa(xNormToque: Float, yNormToque: Float): PontoMapa? {
        for (p in pontosExploracao) {
            if (hypot(p.xNorm - xNormToque, p.yNorm - yNormToque) < 0.045f) {
                return p
            }
        }
        return null
    }

    fun dispararInvasaoVisual() {
        repeat(3) { i ->
            agentes.add(
                AgenteVivo(
                    xNorm = 0.88f + i * 0.015f,
                    yNorm = 0.48f + (i - 1) * 0.02f,
                    rotaAtual = rotaInvasaoInimiga,
                    indicePonto = 0,
                    indoParaDestino = true,
                    tipo = "INIMIGO",
                    velocidade = 0.022f,
                    hpCombate = 100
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

        desenharEstradasContinentais(canvas, w, h)
                desenharPontosExploracao(canvas, w, h)
        atualizarEDesenharParticulas(canvas, w, h, dt)
        atualizarEDesenharAgentes(canvas, w, h, dt)

        postInvalidateOnAnimation()
    }

    private fun desenharEstradasContinentais(canvas: Canvas, w: Float, h: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.argb(140, 115, 88, 56)
        paint.strokeWidth = 26f

        for (p in pontosExploracao) {
            canvas.drawLine(0.50f * w, 0.50f * h, p.xNorm * w, p.yNorm * h, paint)
        }
        paint.style = Paint.Style.FILL
    }

    private fun desenharPontosExploracao(canvas: Canvas, w: Float, h: Float) {
        for (p in pontosExploracao) {
            val px = p.xNorm * w
            val py = p.yNorm * h

            paint.color = when (p.tipo) {
                "OURO" -> Color.parseColor("#D97706")
                "PEDRA" -> Color.parseColor("#475569")
                "MADEIRA" -> Color.parseColor("#15803D")
                else -> Color.parseColor("#B91C1C")
            }
            canvas.drawCircle(px, py, 28f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = Color.parseColor("#FDE047")
            canvas.drawCircle(px, py, 28f, paint)
            paint.style = Paint.Style.FILL

            paint.color = Color.WHITE
            paint.textSize = 20f
            paint.textAlign = Paint.Align.CENTER
            val icone = when (p.tipo) {
                "OURO" -> "🪙"
                "PEDRA" -> "🪨"
                "MADEIRA" -> "🪵"
                else -> "⚔️"
            }
            canvas.drawText(icone, px, py + 7f, paint)

            paint.textSize = 13f
            paint.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText("${p.titulo} (${p.quantidade})", px, py + 46f, paint)
        }
    }

    private fun atualizarEDesenharParticulas(canvas: Canvas, w: Float, h: Float, dt: Float) {
        val it = particulas.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.xNorm += p.velX * dt
            p.yNorm += p.velY * dt
            if (p.cresce) p.raio = (p.raio + 2f * dt).coerceAtMost(8f)
            p.alpha = (p.alpha - (280f * dt).toInt()).coerceAtLeast(0)

            if (p.alpha <= 0) {
                it.remove()
            } else {
                paint.color = Color.argb(p.alpha, Color.red(p.cor), Color.green(p.cor), Color.blue(p.cor))
                canvas.drawCircle(p.xNorm * w, p.yNorm * h, p.raio, paint)
            }
        }
    }

    private fun atualizarEDesenharAgentes(canvas: Canvas, w: Float, h: Float, dt: Float) {
        agentes.sortBy { it.yNorm }

        val inimigos = agentes.filter { it.tipo == "INIMIGO" }
        val defensores = agentes.filter { it.tipo == "SOLDADO" || it.tipo == "ARQUEIRO" || it.tipo == "CAVALO" }

        for (inimigo in inimigos) {
            for (defensor in defensores) {
                val distCombate = hypot(inimigo.xNorm - defensor.xNorm, inimigo.yNorm - defensor.yNorm)
                if (distCombate < 0.04f) {
                    inimigo.hpCombate -= (45f * dt).toInt().coerceAtLeast(1)
                    if (Random.nextFloat() < 0.25f && particulas.size < 15) {
                        particulas.add(
                            ParticulaEfeito(
                                xNorm = (inimigo.xNorm + defensor.xNorm) / 2f,
                                yNorm = (inimigo.yNorm + defensor.yNorm) / 2f - 0.01f,
                                raio = 3.5f,
                                alpha = 220,
                                velY = -0.008f,
                                velX = (Random.nextFloat() - 0.5f) * 0.015f,
                                cor = Color.rgb(255, 225, 100),
                                cresce = false
                            )
                        )
                    }
                }
            }
        }
        agentes.removeAll { it.tipo == "INIMIGO" && it.hpCombate <= 0 }

        for (ag in agentes) {
            val alvoAtual = ag.rotaAtual[ag.indicePonto]
            val dx = alvoAtual.first - ag.xNorm
            val dy = alvoAtual.second - ag.yNorm
            val dist = hypot(dx, dy)

            if (dx != 0f) ag.olhandoDireita = dx > 0f

            if (dist < 0.008f) {
                if (ag.indoParaDestino) {
                    if (ag.indicePonto < ag.rotaAtual.size - 1) {
                        ag.indicePonto++
                    } else {
                        ag.indoParaDestino = false
                        ag.indicePonto = (ag.indicePonto - 1).coerceAtLeast(0)
                    }
                } else {
                    if (ag.indicePonto > 0) {
                        ag.indicePonto--
                    } else {
                        ag.indoParaDestino = true
                        ag.indicePonto = 1.coerceAtMost(ag.rotaAtual.size - 1)
                    }
                }
            } else {
                ag.xNorm += (dx / dist) * ag.velocidade * dt
                ag.yNorm += (dy / dist) * ag.velocidade * dt
                ag.fasePasso += dt * (if (ag.tipo == "CAVALO") 14f else 9f)
            }

            desenharAgenteNaTela(canvas, ag, ag.xNorm * w, ag.yNorm * h)
        }
    }

    private fun desenharAgenteNaTela(canvas: Canvas, ag: AgenteVivo, px: Float, py: Float) {
        val balanco = sin(ag.fasePasso) * 2.5f
        val sprite = spritesRecortados[ag.tipo]

        paint.color = Color.argb(120, 8, 10, 12)
        val largSombra = if (ag.tipo == "CAVALO") 30f else 18f
        canvas.drawOval(px - largSombra, py - 4f, px + largSombra, py + 8f, paint)

        if (sprite != null) {
            canvas.save()
            if (!ag.olhandoDireita) {
                canvas.scale(-1f, 1f, px, py)
            }
            val left = px - (sprite.width / 2f)
            val top = py - sprite.height + 12f + balanco
            canvas.drawBitmap(sprite, left, top, paint)
            canvas.restore()
        } else {
            paint.color = when (ag.tipo) {
                "INIMIGO" -> Color.parseColor("#B91C1C")
                "CAVALO" -> Color.parseColor("#1D4ED8")
                "SOLDADO", "ARQUEIRO" -> Color.parseColor("#2563EB")
                else -> Color.parseColor("#D97706")
            }
            canvas.drawCircle(px, py - 16f + balanco, 13f, paint)
            paint.color = Color.WHITE
            paint.textSize = 16f
            paint.textAlign = Paint.Align.CENTER
            val sigla = when (ag.tipo) {
                "INIMIGO" -> "⚔️"
                "CAVALO" -> "🐎"
                "SOLDADO" -> "🛡️"
                "ARQUEIRO" -> "🏹"
                else -> "🌾"
            }
            canvas.drawText(sigla, px, py - 10f + balanco, paint)
        }
    }
}

