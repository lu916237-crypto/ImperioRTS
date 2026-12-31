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
        val cor: Int
    )

    private val agentes = mutableListOf<AgenteVivo>()
    private val particulas = mutableListOf<ParticulaEfeito>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var ultimoTempo = System.nanoTime()

    // Cache das imagens reais recortadas (fundo branco removido automaticamente)
    private val spritesRecortados = mutableMapOf<String, Bitmap?>()

    // ROTAS MAPEADAS EXCLUSIVAMENTE NAS ESTRADAS DE TERRA E CAMPOS (Nunca atravessam casas!)
    private val rotaColheitaTrigo = listOf(
        Pair(0.46f, 0.48f), // Praça central
        Pair(0.49f, 0.41f), // Estrada central norte
        Pair(0.56f, 0.36f), // Porteira do campo
        Pair(0.68f, 0.35f), // Meio da plantação de trigo
        Pair(0.78f, 0.33f)  // Fundo do trigal
    )

    private val rotaSerrariaMadeira = listOf(
        Pair(0.46f, 0.48f), // Praça central
        Pair(0.48f, 0.56f), // Estrada sul
        Pair(0.54f, 0.63f), // Curva da cerca
        Pair(0.62f, 0.67f)  // Pilha de toras de madeira
    )

    private val rotaPatrulhaCidade = listOf(
        Pair(0.41f, 0.22f), // Entrada norte
        Pair(0.47f, 0.34f), // Cruzamento norte
        Pair(0.46f, 0.48f), // Centro da vila
        Pair(0.49f, 0.62f), // Estrada sul
        Pair(0.53f, 0.78f)  // Portão sul
    )

    private val rotaPatrulhaLeste = listOf(
        Pair(0.56f, 0.36f), // Porteira leste
        Pair(0.68f, 0.48f), // Caminho lateral direito
        Pair(0.78f, 0.56f), // Estrada das carroças
        Pair(0.88f, 0.62f)  // Fronteira leste
    )

    private val rotaInvasaoInimiga = listOf(
        Pair(0.95f, 0.58f), // Borda leste (onde inimigos surgem)
        Pair(0.84f, 0.56f), // Estrada das carroças
        Pair(0.70f, 0.49f), // Aproximação da cerca
        Pair(0.56f, 0.38f), // Porteira da vila
        Pair(0.47f, 0.46f)  // Centro da praça
    )

    private val pontoFogueira1 = Pair(0.32f, 0.25f)
    private val pontoFogueira2 = Pair(0.24f, 0.75f)

    init {
        carregarSpritesReais()
        inicializarPopulacao()
    }

    // Carrega as fotos da pasta drawable e remove automaticamente o fundo branco puro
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
                    val tamanhoAlvo = if (tipo == "CAVALO") 135 else 105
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
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            // Torna transparente tudo que for branco ou cinza muito claro do fundo
            if (r > 232 && g > 232 && b > 232) {
                pixels[i] = Color.TRANSPARENT
            }
        }
        resultado.setPixels(pixels, 0, w, 0, 0, w, h)
        return resultado
    }

    private fun inicializarPopulacao() {
        agentes.clear()

        // 3 Aldeões na rota da colheita de trigo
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
                    velocidade = 0.022f + Random.nextFloat() * 0.005f
                )
            )
        }

        // 2 Lenhadores na rota da serraria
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
                    velocidade = 0.020f + Random.nextFloat() * 0.005f
                )
            )
        }

        sincronizarExercitoVisual()
        gerarPatrulhaInimigaBordas()
    }

    fun sincronizarExercitoVisual() {
        agentes.removeAll { it.tipo == "SOLDADO" || it.tipo == "ARQUEIRO" || it.tipo == "CAVALO" }

        val qtdSoldados = (engine.estado.exercito[TipoTropa.LANCEIRO] ?: 0).coerceIn(2, 6)
        val qtdArqueiros = (engine.estado.exercito[TipoTropa.ARQUEIRO] ?: 0).coerceIn(1, 5)
        val qtdCavalos = (engine.estado.exercito[TipoTropa.CAVALEIRO] ?: 0).coerceIn(1, 4)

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
                    velocidade = 0.026f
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
                    velocidade = 0.025f
                )
            )
        }

        repeat(qtdCavalos) { i ->
            val idx = i % rotaPatrulhaLeste.size
            agentes.add(
                AgenteVivo(
                    xNorm = rotaPatrulhaLeste[idx].first,
                    yNorm = rotaPatrulhaLeste[idx].second,
                    rotaAtual = rotaPatrulhaLeste,
                    indicePonto = idx,
                    indoParaDestino = true,
                    tipo = "CAVALO",
                    velocidade = 0.045f
                )
            )
        }
    }

    fun gerarPatrulhaInimigaBordas() {
        agentes.removeAll { it.tipo == "INIMIGO" }
        val rotaBorda = listOf(Pair(0.94f, 0.42f), Pair(0.92f, 0.65f))
        repeat(2) { i ->
            agentes.add(
                AgenteVivo(
                    xNorm = rotaBorda[i].first,
                    yNorm = rotaBorda[i].second,
                    rotaAtual = rotaBorda,
                    indicePonto = i,
                    indoParaDestino = true,
                    tipo = "INIMIGO",
                    velocidade = 0.022f
                )
            )
        }
    }

    fun dispararInvasaoVisual() {
        repeat(3) { i ->
            agentes.add(
                AgenteVivo(
                    xNorm = 0.96f + i * 0.02f,
                    yNorm = 0.56f + (i - 1) * 0.03f,
                    rotaAtual = rotaInvasaoInimiga,
                    indicePonto = 0,
                    indoParaDestino = true,
                    tipo = "INIMIGO",
                    velocidade = 0.032f,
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

        atualizarEDesenharParticulas(canvas, w, h, dt)
        atualizarEDesenharAgentes(canvas, w, h, dt)

        postInvalidateOnAnimation()
    }

    private fun atualizarEDesenharParticulas(canvas: Canvas, w: Float, h: Float, dt: Float) {
        if (Random.nextFloat() < 0.10f && particulas.size < 16) {
            val origem = if (Random.nextBoolean()) pontoFogueira1 else pontoFogueira2
            particulas.add(
                ParticulaEfeito(
                    xNorm = origem.first + (Random.nextFloat() - 0.5f) * 0.005f,
                    yNorm = origem.second,
                    raio = 2.5f + Random.nextFloat() * 2.5f,
                    alpha = 38,
                    velY = -0.020f,
                    velX = 0.005f,
                    cor = Color.rgb(230, 230, 235)
                )
            )
        }

        val it = particulas.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.xNorm += p.velX * dt
            p.yNorm += p.velY * dt
            p.raio += 4f * dt
            p.alpha = (p.alpha - (35f * dt).toInt()).coerceAtLeast(0)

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
                if (distCombate < 0.06f) {
                    inimigo.hpCombate -= (45f * dt).toInt().coerceAtLeast(1)
                    if (Random.nextFloat() < 0.35f) {
                        particulas.add(
                            ParticulaEfeito(
                                xNorm = (inimigo.xNorm + defensor.xNorm) / 2f,
                                yNorm = (inimigo.yNorm + defensor.yNorm) / 2f - 0.02f,
                                raio = 4f,
                                alpha = 220,
                                velY = -0.01f,
                                velX = (Random.nextFloat() - 0.5f) * 0.03f,
                                cor = Color.rgb(255, 215, 0)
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

            if (dist < 0.012f) {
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
                ag.fasePasso += dt * (if (ag.tipo == "CAVALO") 15f else 10f)
            }

            desenharAgenteNaTela(canvas, ag, ag.xNorm * w, ag.yNorm * h)
        }
    }

    private fun desenharAgenteNaTela(canvas: Canvas, ag: AgenteVivo, px: Float, py: Float) {
        val balanco = sin(ag.fasePasso) * 3.0f
        val sprite = spritesRecortados[ag.tipo]

        paint.color = Color.argb(115, 8, 10, 12)
        val largSombra = if (ag.tipo == "CAVALO") 34f else 20f
        canvas.drawOval(px - largSombra, py - 4f, px + largSombra, py + 10f, paint)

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
            canvas.drawCircle(px, py - 18f + balanco, 11f, paint)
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
            canvas.drawText(sigla, px, py - 12f + balanco, paint)
        }
    }
}
