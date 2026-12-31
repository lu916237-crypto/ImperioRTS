package com.seuapp.imperio

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.hypot
import kotlin.random.Random

class KingdomMapView(context: Context, private val engine: EmpireEngine) : View(context) {

    data class EntidadeMapa(
        val id: String,
        val nome: String,
        val tipo: String, // "MINA_OURO", "PEDREIRA", "FLORESTA", "BARBARO", "CASTELO_INIMIGO"
        val nivel: Int,
        val x: Float,
        val y: Float,
        var recursoRestante: Int
    )

    private data class MarchaExercito(
        var xAtual: Float,
        var yAtual: Float,
        val origemX: Float,
        val origemY: Float,
        val destinoX: Float,
        val destinoY: Float,
        val alvo: EntidadeMapa,
        var voltando: Boolean = false
    )

    private val entidades = mutableListOf<EntidadeMapa>()
    private val marchas = mutableListOf<MarchaExercito>()
    private val arvoresDecorativas = mutableListOf<Triple<Float, Float, Float>>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var ultimoTempo = System.nanoTime()

    val larguraMapa = 4000f
    val alturaMapa = 3000f
    val casteloX = 2000f
    val casteloY = 1500f

    init {
        gerarTerrenoEEntidades()
    }

    private fun gerarTerrenoEEntidades() {
        val rnd = Random(42)
        // Gera 280 árvores e colinas espalhadas para dar textura real ao continente
        repeat(280) {
            val ax = rnd.nextFloat() * larguraMapa
            val ay = rnd.nextFloat() * alturaMapa
            if (hypot(ax - casteloX, ay - casteloY) > 280f) {
                arvoresDecorativas.add(Triple(ax, ay, 22f + rnd.nextFloat() * 24f))
            }
        }

        entidades.clear()
        entidades.add(EntidadeMapa("ouro1", "Mina de Ouro Real", "MINA_OURO", 2, 1350f, 950f, 1200))
        entidades.add(EntidadeMapa("ouro2", "Veio Dourado do Leste", "MINA_OURO", 3, 2850f, 1100f, 1800))
        entidades.add(EntidadeMapa("pedra1", "Pedreira de Granito", "PEDREIRA", 2, 1200f, 2050f, 1500))
        entidades.add(EntidadeMapa("mad1", "Bosque Ancestral", "FLORESTA", 1, 2650f, 2150f, 2000))
        entidades.add(EntidadeMapa("barb1", "Acampamento Bárbaro", "BARBARO", 1, 2550f, 1450f, 500))
        entidades.add(EntidadeMapa("barb2", "Horda Saqueadora Norte", "BARBARO", 2, 1950f, 750f, 850))
        entidades.add(EntidadeMapa("cast1", "Forte do Barão Aldric", "CASTELO_INIMIGO", 3, 3250f, 1750f, 2500))
        entidades.add(EntidadeMapa("cast2", "Cidadela de Pedra Negra", "CASTELO_INIMIGO", 5, 850f, 1350f, 4000))
    }

    fun tocarNoMapa(xMundo: Float, yMundo: Float): EntidadeMapa? {
        for (ent in entidades) {
            if (hypot(ent.x - xMundo, ent.y - yMundo) < 110f) {
                return ent
            }
        }
        return null
    }

    fun iniciarMarcha(alvo: EntidadeMapa) {
        marchas.add(
            MarchaExercito(
                xAtual = casteloX,
                yAtual = casteloY,
                origemX = casteloX,
                origemY = casteloY,
                destinoX = alvo.x,
                destinoY = alvo.y,
                alvo = alvo
            )
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val agora = System.nanoTime()
        val dt = ((agora - ultimoTempo) / 1_000_000_000.0f).coerceIn(0.001f, 0.05f)
        ultimoTempo = agora

        // 1. Gramado continental texturizado com gradiente
        paint.shader = RadialGradient(
            casteloX, casteloY, 2400f,
            intArrayOf(Color.parseColor("#3B522B"), Color.parseColor("#283A1E"), Color.parseColor("#1B2814")),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, larguraMapa, alturaMapa, paint)
        paint.shader = null

        // 2. Rio sinuoso cruzando o reino
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 95f
        paint.color = Color.parseColor("#1E4E68")
        val rioPath = Path().apply {
            moveTo(0f, 2300f)
            cubicTo(1100f, 2100f, 1600f, 2600f, 2600f, 2400f)
            lineTo(larguraMapa, 2650f)
        }
        canvas.drawPath(rioPath, paint)

        // 3. Estradas principais conectando seu Castelo aos pontos do reino
        paint.strokeWidth = 34f
        paint.color = Color.parseColor("#6E5436")
        for (ent in entidades) {
            canvas.drawLine(casteloX, casteloY, ent.x, ent.y, paint)
        }
        paint.style = Paint.Style.FILL

        // 4. Florestas espalhadas pelo terreno
        for ((ax, ay, raio) in arvoresDecorativas) {
            paint.color = Color.argb(90, 10, 18, 8)
            canvas.drawCircle(ax + 8f, ay + 10f, raio, paint)
            paint.color = Color.parseColor("#1E3516")
            canvas.drawCircle(ax, ay, raio, paint)
            paint.color = Color.parseColor("#2D4F21")
            canvas.drawCircle(ax - 5f, ay - 5f, raio * 0.65f, paint)
        }

        // 5. Seu Castelo Principal no centro do Reino
        desenharCasteloJogador(canvas)

        // 6. Recursos e Inimigos espalhados pelo Reino
        for (ent in entidades) {
            desenharEntidadeReino(canvas, ent)
        }

        // 7. Tropas marchando em tempo real pelas estradas
        atualizarEDesenharMarchas(canvas, dt)

        postInvalidateOnAnimation()
    }

    private fun desenharCasteloJogador(canvas: Canvas) {
        // Aura dourada do território imperial
        paint.color = Color.argb(45, 229, 193, 88)
        canvas.drawCircle(casteloX, casteloY, 175f, paint)

        paint.color = Color.parseColor("#1E3A8A")
        canvas.drawCircle(casteloX, casteloY, 85f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 6f
        paint.color = Color.parseColor("#F59E0B")
        canvas.drawCircle(casteloX, casteloY, 85f, paint)
        paint.style = Paint.Style.FILL

        paint.color = Color.WHITE
        paint.textSize = 46f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("🏰", casteloX, casteloY + 16f, paint)

        paint.textSize = 24f
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.color = Color.parseColor("#FDE047")
        canvas.drawText("SUA CIDADELA (${engine.estado.eraAtual.titulo})", casteloX, casteloY + 125f, paint)
    }

    private fun desenharEntidadeReino(canvas: Canvas, ent: EntidadeMapa) {
        val corFundo = when (ent.tipo) {
            "MINA_OURO" -> Color.parseColor("#B45309")
            "PEDREIRA" -> Color.parseColor("#334155")
            "FLORESTA" -> Color.parseColor("#15803D")
            "BARBARO" -> Color.parseColor("#991B1B")
            else -> Color.parseColor("#581C87")
        }

        paint.color = corFundo
        canvas.drawCircle(ent.x, ent.y, 62f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = Color.parseColor("#F4E4BC")
        canvas.drawCircle(ent.x, ent.y, 62f, paint)
        paint.style = Paint.Style.FILL

        val icone = when (ent.tipo) {
            "MINA_OURO" -> "🪙"
            "PEDREIRA" -> "🪨"
            "FLORESTA" -> "🪵"
            "BARBARO" -> "⚔️"
            else -> "🏴"
        }
        paint.color = Color.WHITE
        paint.textSize = 36f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(icone, ent.x, ent.y + 13f, paint)

        paint.textSize = 20f
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText("Nv.${ent.nivel} ${ent.nome}", ent.x, ent.y + 92f, paint)
    }

    private fun atualizarEDesenharMarchas(canvas: Canvas, dt: Float) {
        val it = marchas.iterator()
        while (it.hasNext()) {
            val m = it.next()
            val tx = if (m.voltando) m.origemX else m.destinoX
            val ty = if (m.voltando) m.origemY else m.destinoY
            val dx = tx - m.xAtual
            val dy = ty - m.yAtual
            val dist = hypot(dx, dy)

            if (dist < 25f) {
                if (!m.voltando) {
                    m.voltando = true
                    when (m.alvo.tipo) {
                        "MINA_OURO" -> engine.estado.ouro += 150
                        "PEDREIRA" -> engine.estado.pedra += 150
                        "FLORESTA" -> engine.estado.madeira += 200
                        else -> {
                            engine.estado.ouro += 250
                            engine.estado.comida += 300
                        }
                    }
                } else {
                    it.remove()
                    continue
                }
            } else {
                val vel = 240f
                m.xAtual += (dx / dist) * vel * dt
                m.yAtual += (dy / dist) * vel * dt
            }

            // Linha pontilhada da rota de marcha
            paint.color = Color.parseColor("#38BDF8")
            paint.strokeWidth = 6f
            canvas.drawLine(m.xAtual, m.yAtual, tx, ty, paint)

            // Ícone do pelotão marchando
            paint.color = Color.parseColor("#1D4ED8")
            canvas.drawCircle(m.xAtual, m.yAtual, 30f, paint)
            paint.color = Color.WHITE
            paint.textSize = 24f
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText("🐎", m.xAtual, m.yAtual + 9f, paint)
        }
    }
}
