package com.seuapp.imperio

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.util.PriorityQueue
import kotlin.math.*

enum class TipoTerreno(val caminhavel: Boolean) {
    GRAMA(true),
    ESTRADA(true),
    FAZENDA(true),
    FLORESTA(false),
    MINA_OURO(false),
    ARBUSTO(false),
    BASE_JOGADOR(false),
    BASE_INIMIGO(false),
    QUARTEL_JOGADOR(false),
    QUARTEL_INIMIGO(false),
    TORRE_JOGADOR(false)
}

data class Celula(val x: Int, val y: Int, var terreno: TipoTerreno = TipoTerreno.GRAMA, var recurso: Int = 0)

class MapaGrid(val largura: Int = 28, val altura: Int = 28, val tileW: Float = 140f, val tileH: Float = 70f) {
    val grade = Array(largura) { x -> Array(altura) { y -> Celula(x, y) } }

    init { gerarMapa() }

    private fun gerarMapa() {
        for (x in 0 until largura) {
            for (y in 0 until altura) {
                if ((x > 6 || y > 6) && (x < largura - 7 || y < altura - 7)) {
                    when ((0..100).random()) {
                        in 0..13 -> { grade[x][y].terreno = TipoTerreno.FLORESTA; grade[x][y].recurso = 150 }
                        in 14..17 -> { grade[x][y].terreno = TipoTerreno.MINA_OURO; grade[x][y].recurso = 300 }
                        in 18..21 -> { grade[x][y].terreno = TipoTerreno.ARBUSTO; grade[x][y].recurso = 120 }
                    }
                }
            }
        }
        for (i in 2..6) { grade[i][5].terreno = TipoTerreno.ESTRADA; grade[5][i].terreno = TipoTerreno.ESTRADA }
        ocuparArea(2, 2, 2, 2, TipoTerreno.BASE_JOGADOR)
        ocuparArea(largura - 4, altura - 4, 2, 2, TipoTerreno.BASE_INIMIGO)
    }

    fun ocuparArea(x0: Int, y0: Int, w: Int, h: Int, tipo: TipoTerreno) {
        for (x in x0 until (x0 + w).coerceAtMost(largura)) {
            for (y in y0 until (y0 + h).coerceAtMost(altura)) {
                grade[x][y].terreno = tipo
            }
        }
    }

    fun podeAndar(x: Int, y: Int): Boolean =
        x in 0 until largura && y in 0 until altura && grade[x][y].terreno.caminhavel

    fun gridParaIso(gx: Float, gy: Float): PointF {
        val sx = (gx - gy) * (tileW / 2f)
        val sy = (gx + gy) * (tileH / 2f)
        return PointF(sx, sy)
    }

    fun isoParaGrid(sx: Float, sy: Float): PointF {
        val gx = (sx / (tileW / 2f) + sy / (tileH / 2f)) / 2f
        val gy = (sy / (tileH / 2f) - sx / (tileW / 2f)) / 2f
        return PointF(gx, gy)
    }
}

data class Ponto(val x: Int, val y: Int)

private class NoAStar(val p: Ponto, val pai: NoAStar?, val g: Int, val h: Int) : Comparable<NoAStar> {
    val f: Int get() = g + h
    override fun compareTo(other: NoAStar): Int = this.f - other.f
}

object Pathfinder {
    fun encontrarCaminho(mapa: MapaGrid, inicio: Ponto, destino: Ponto): List<Ponto> {
        val alvo = if (mapa.podeAndar(destino.x, destino.y)) destino
        else vizinhoLivreMaisProximo(mapa, inicio, destino) ?: return emptyList()

        val abertos = PriorityQueue<NoAStar>()
        val fechados = HashSet<Ponto>()
        abertos.add(NoAStar(inicio, null, 0, dist(inicio, alvo)))

        val dirs = listOf(
            Ponto(0, -1), Ponto(0, 1), Ponto(-1, 0), Ponto(1, 0),
            Ponto(-1, -1), Ponto(1, -1), Ponto(-1, 1), Ponto(1, 1)
        )

        while (abertos.isNotEmpty()) {
            val atual = abertos.poll() ?: break
            if (atual.p == alvo) {
                val lista = mutableListOf<Ponto>()
                var n: NoAStar? = atual
                while (n?.pai != null) { lista.add(n.p); n = n.pai }
                return lista.reversed()
            }
            fechados.add(atual.p)
            for (d in dirs) {
                val v = Ponto(atual.p.x + d.x, atual.p.y + d.y)
                if (v in fechados || !mapa.podeAndar(v.x, v.y)) continue
                val ng = atual.g + if (d.x != 0 && d.y != 0) 14 else 10
                if (abertos.none { it.p == v && it.g <= ng }) abertos.add(NoAStar(v, atual, ng, dist(v, alvo)))
            }
        }
        return emptyList()
    }

    fun vizinhoLivreMaisProximo(mapa: MapaGrid, origem: Ponto, alvo: Ponto): Ponto? {
        var melhor: Ponto? = null
        var menor = Int.MAX_VALUE
        for (dx in -1..1) for (dy in -1..1) {
            val nx = alvo.x + dx; val ny = alvo.y + dy
            if (mapa.podeAndar(nx, ny)) {
                val d = dist(origem, Ponto(nx, ny))
                if (d < menor) { menor = d; melhor = Ponto(nx, ny) }
            }
        }
        return melhor
    }

    private fun dist(a: Ponto, b: Ponto): Int = (abs(a.x - b.x) + abs(a.y - b.y)) * 10
}

enum class TipoUnidade { ALDEAO, SOLDADO, ARQUEIRO }
enum class EstadoUnidade { PARADO, MOVENDO, COLETANDO, ENTREGANDO, ATACANDO }

class Unidade(val ehJogador: Boolean, val tipo: TipoUnidade, var gx: Float, var gy: Float) {
    var vidaMax: Int = when (tipo) { TipoUnidade.ALDEAO -> 45; TipoUnidade.SOLDADO -> 110; TipoUnidade.ARQUEIRO -> 70 }
    var vida: Int = vidaMax
    val dano: Int = when (tipo) { TipoUnidade.ALDEAO -> 4; TipoUnidade.SOLDADO -> 18; TipoUnidade.ARQUEIRO -> 14 }
    val alcanceGrid: Float = if (tipo == TipoUnidade.ARQUEIRO) 4.5f else 1.3f
    val velocidadeGrid: Float = if (tipo == TipoUnidade.ALDEAO) 1.9f else 2.2f

    var selecionada = false
    var estado = EstadoUnidade.PARADO
    var caminho: MutableList<Ponto> = mutableListOf()
    var alvoRecurso: Ponto? = null
    var tipoCarregado: TipoTerreno? = null
    var cargaAtual = 0
    var timerAcao = 0f
    var animacao = 0f
    var alvoInimigo: Unidade? = null
    var atacandoBaseInimiga = false
}

class TorreDefesa(val gx: Float, val gy: Float) {
    var timerTiro = 0f
    val alcance = 5.5f
    val dano = 15
}

class Projetil(var gx: Float, var gy: Float, val destGx: Float, val destGy: Float) { var ativo = true }

// Gerenciador automático de Sprites PNG (carrega da pasta drawable e remove fundo branco se houver)
class SpriteManager(private val context: Context) {
    private val cache = mutableMapOf<String, Bitmap?>()

    fun obter(nome: String): Bitmap? {
        if (cache.containsKey(nome)) return cache[nome]
        val resId = context.resources.getIdentifier(nome, "drawable", context.packageName)
        if (resId == 0) {
            cache[nome] = null
            return null
        }
        val original = BitmapFactory.decodeResource(context.resources, resId) ?: return null
        val limpo = removerFundoBranco(original)
        cache[nome] = limpo
        return limpo
    }

    private fun removerFundoBranco(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
            if (r > 235 && g > 235 && b > 235) pixels[i] = Color.TRANSPARENT
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }
}

class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {
    private var thread: Thread? = null
    @Volatile private var rodando = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val sprites = SpriteManager(context)

    private val mapa = MapaGrid(28, 28, 140f, 70f)
    private val unidades = mutableListOf<Unidade>()
    private val torres = mutableListOf<TorreDefesa>()
    private val projeteis = mutableListOf<Projetil>()

    private var comida = 160; private var madeira = 200; private var ouro = 120
    private var vidaBaseJogador = 1000; private var temQuartelJogador = false
    private var fazendasCriadas = 0

    private var comidaIA = 150; private var madeiraIA = 150; private var ouroIA = 100
    private var vidaBaseInimiga = 1000; private var temQuartelInimigo = false
    private var timerIA = 0f

    private var camX = -450f; private var camY = -40f
    private var zoom = 1.0f
    private var toqueInicialX = 0f; private var toqueInicialY = 0f
    private var arrastandoCamera = false
    private var mensagemTela = "Use 2 dedos para Zoom e construa Torres para defender!"
    private var timerMensagem = 4.5f
    private var fimDeJogo: String? = null

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            zoom = (zoom * detector.scaleFactor).coerceIn(0.65f, 2.1f)
            return true
        }
    })

    init { holder.addCallback(this); iniciarPartida() }

    private fun iniciarPartida() {
        unidades.clear(); torres.clear(); projeteis.clear(); fazendasCriadas = 0
        unidades.add(Unidade(true, TipoUnidade.ALDEAO, 4.5f, 2.5f))
        unidades.add(Unidade(true, TipoUnidade.ALDEAO, 4.5f, 3.5f))
        unidades.add(Unidade(true, TipoUnidade.SOLDADO, 3.5f, 5.5f))

        val f = (mapa.largura - 5).toFloat()
        unidades.add(Unidade(false, TipoUnidade.ALDEAO, f, f))
        unidades.add(Unidade(false, TipoUnidade.ALDEAO, f + 1f, f))
        unidades.add(Unidade(false, TipoUnidade.SOLDADO, f, f + 1f))
    }

    fun retomar() { rodando = true; thread = Thread(this); thread?.start() }
    fun pausar() { rodando = false; thread?.join() }
    override fun surfaceCreated(holder: SurfaceHolder) {}
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (camX == -450f) camX = -width / 2f + 120f
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) { pausar() }

    override fun run() {
        var ultimoTempo = System.nanoTime()
        while (rodando) {
            val agora = System.nanoTime()
    private fun atualizar(dt: Float) {
        if (timerMensagem > 0f) timerMensagem -= dt
        timerIA += dt
        if (timerIA >= 3.8f) { timerIA = 0f; executarTurnoIA() }

        for (t in torres) {
            t.timerTiro += dt
            if (t.timerTiro >= 1.2f) {
                val alvo = unidades.firstOrNull { !it.ehJogador && it.vida > 0 && hypot(it.gx - t.gx, it.gy - t.gy) <= t.alcance }
                if (alvo != null) {
                    t.timerTiro = 0f
                    alvo.vida -= t.dano
                    projeteis.add(Projetil(t.gx, t.gy, alvo.gx, alvo.gy))
                }
            }
        }

        for (p in projeteis) {
            val dx = p.destGx - p.gx; val dy = p.destGy - p.gy
            val dist = hypot(dx, dy)
            if (dist < 0.3f) p.ativo = false
            else { p.gx += (dx / dist) * 8.0f * dt; p.gy += (dy / dist) * 8.0f * dt }
        }
        projeteis.removeAll { !it.ativo }

        val mortos = mutableListOf<Unidade>()
        for (u in unidades) {
            if (u.vida <= 0) { mortos.add(u); continue }
            u.animacao += dt * 8f

            if (u.caminho.isNotEmpty()) {
                val alvo = u.caminho.first()
                val ax = alvo.x + 0.5f; val ay = alvo.y + 0.5f
                val dx = ax - u.gx; val dy = ay - u.gy
                val dist = hypot(dx, dy)
                if (dist < 0.12f) {
                    u.gx = ax; u.gy = ay; u.caminho.removeAt(0)
                } else {
                    u.gx += (dx / dist) * u.velocidadeGrid * dt
                    u.gy += (dy / dist) * u.velocidadeGrid * dt
                }
                continue
            }

            when (u.estado) {
                EstadoUnidade.MOVENDO -> u.estado = EstadoUnidade.PARADO
                EstadoUnidade.COLETANDO -> {
                    val recPos = u.alvoRecurso
                    if (recPos != null && mapa.grade[recPos.x][recPos.y].recurso > 0) {
                        val cel = mapa.grade[recPos.x][recPos.y]
                        u.timerAcao += dt
                        if (u.timerAcao >= 1.7f) {
                            u.timerAcao = 0f
                            val extraido = min(15, cel.recurso)
                            if (cel.terreno != TipoTerreno.FAZENDA) cel.recurso -= extraido
                            u.cargaAtual += extraido; u.tipoCarregado = cel.terreno
                            if (cel.recurso <= 0 && cel.terreno != TipoTerreno.FAZENDA) cel.terreno = TipoTerreno.GRAMA
                            u.estado = EstadoUnidade.ENTREGANDO
                            val baseDestino = if (u.ehJogador) Ponto(2, 2) else Ponto(mapa.largura - 4, mapa.altura - 4)
                            u.caminho = Pathfinder.encontrarCaminho(mapa, Ponto(u.gx.toInt(), u.gy.toInt()), baseDestino).toMutableList()
                        }
                    } else u.estado = EstadoUnidade.PARADO
                }
                EstadoUnidade.ENTREGANDO -> {
                    if (u.ehJogador) {
                        when (u.tipoCarregado) {
                            TipoTerreno.FLORESTA -> madeira += u.cargaAtual
                            TipoTerreno.MINA_OURO -> ouro += u.cargaAtual
                            TipoTerreno.ARBUSTO, TipoTerreno.FAZENDA -> comida += u.cargaAtual
                            else -> {}
                        }
                    } else {
                        when (u.tipoCarregado) {
                            TipoTerreno.FLORESTA -> madeiraIA += u.cargaAtual
                            TipoTerreno.MINA_OURO -> ouroIA += u.cargaAtual
                            TipoTerreno.ARBUSTO, TipoTerreno.FAZENDA -> comidaIA += u.cargaAtual
                            else -> {}
                        }
                    }
                    u.cargaAtual = 0
                    val recPos = u.alvoRecurso
                    if (recPos != null && (mapa.grade[recPos.x][recPos.y].recurso > 0 || mapa.grade[recPos.x][recPos.y].terreno == TipoTerreno.FAZENDA)) {
                        u.estado = EstadoUnidade.COLETANDO
                        u.caminho = Pathfinder.encontrarCaminho(mapa, Ponto(u.gx.toInt(), u.gy.toInt()), recPos).toMutableList()
                    } else u.estado = EstadoUnidade.PARADO
                }
                EstadoUnidade.ATACANDO -> {
                    u.timerAcao += dt
                    val inimigo = u.alvoInimigo
                    if (inimigo != null && inimigo.vida > 0) {
                        val d = hypot(inimigo.gx - u.gx, inimigo.gy - u.gy)
                        if (d <= u.alcanceGrid) {
                            if (u.timerAcao >= 1.1f) {
                                u.timerAcao = 0f; inimigo.vida -= u.dano
                                if (u.tipo == TipoUnidade.ARQUEIRO) projeteis.add(Projetil(u.gx, u.gy, inimigo.gx, inimigo.gy))
                            }
                        } else {
                            u.caminho = Pathfinder.encontrarCaminho(mapa, Ponto(u.gx.toInt(), u.gy.toInt()), Ponto(inimigo.gx.toInt(), inimigo.gy.toInt())).toMutableList()
                        }
                    } else if (u.atacandoBaseInimiga) {
                        if (u.timerAcao >= 1.1f) {
                            u.timerAcao = 0f
                            val ax = if (u.ehJogador) (mapa.largura - 3f) else 3f
                            val ay = if (u.ehJogador) (mapa.altura - 3f) else 3f
                            if (u.tipo == TipoUnidade.ARQUEIRO) projeteis.add(Projetil(u.gx, u.gy, ax, ay))
                            if (u.ehJogador) {
                                vidaBaseInimiga -= u.dano
                                if (vidaBaseInimiga <= 0) fimDeJogo = "VITÓRIA! Império Inimigo destruído!"
                            } else {
                                vidaBaseJogador -= u.dano
                                if (vidaBaseJogador <= 0) fimDeJogo = "DERROTA! Sua base foi destruída."
                            }
                        }
                    } else u.estado = EstadoUnidade.PARADO
                }
                EstadoUnidade.PARADO -> {
                    if (u.tipo != TipoUnidade.ALDEAO) {
                        val alvoProximo = unidades.firstOrNull {
                            it.ehJogador != u.ehJogador && it.vida > 0 && hypot(it.gx - u.gx, it.gy - u.gy) <= u.alcanceGrid + 1.5f
                        }
                        if (alvoProximo != null) { u.alvoInimigo = alvoProximo; u.estado = EstadoUnidade.ATACANDO }
                    }
                }
            }
        }
        unidades.removeAll(mortos)
    }

    private fun executarTurnoIA() {
        val aldeoesIA = unidades.filter { !it.ehJogador && it.tipo == TipoUnidade.ALDEAO }
        val soldadosIA = unidades.filter { !it.ehJogador && it.tipo != TipoUnidade.ALDEAO }

        for (a in aldeoesIA.filter { it.estado == EstadoUnidade.PARADO }) {
            val inicio = Ponto(a.gx.toInt(), a.gy.toInt())
            val rec = encontrarRecursoMaisProximo(inicio)
            if (rec != null) {
                a.alvoRecurso = rec; a.estado = EstadoUnidade.COLETANDO
                a.caminho = Pathfinder.encontrarCaminho(mapa, inicio, rec).toMutableList()
            }
        }
        if (aldeoesIA.size < 5 && comidaIA >= 50) {
            comidaIA -= 50
            unidades.add(Unidade(false, TipoUnidade.ALDEAO, (mapa.largura - 5).toFloat(), (mapa.altura - 5).toFloat()))
        }
        if (!temQuartelInimigo && madeiraIA >= 100) {
            madeiraIA -= 100; temQuartelInimigo = true
            mapa.ocuparArea(mapa.largura - 6, mapa.altura - 4, 2, 2, TipoTerreno.QUARTEL_INIMIGO)
        }
        if (temQuartelInimigo && comidaIA >= 60 && ouroIA >= 20) {
            comidaIA -= 60; ouroIA -= 20
            val tipo = if ((0..1).random() == 0) TipoUnidade.SOLDADO else TipoUnidade.ARQUEIRO
            unidades.add(Unidade(false, tipo, (mapa.largura - 6).toFloat(), (mapa.altura - 5).toFloat()))
        }
        if (soldadosIA.size >= 4) {
            for (s in soldadosIA.filter { it.estado == EstadoUnidade.PARADO }) {
                s.atacandoBaseInimiga = true; s.estado = EstadoUnidade.ATACANDO
                s.caminho = Pathfinder.encontrarCaminho(mapa, Ponto(s.gx.toInt(), s.gy.toInt()), Ponto(2, 2)).toMutableList()
            }
        }
    }

    private fun encontrarRecursoMaisProximo(origem: Ponto): Ponto? {
        var melhor: Ponto? = null; var menor = Int.MAX_VALUE
        for (x in 0 until mapa.largura) for (y in 0 until mapa.altura) {
            val t = mapa.grade[x][y].terreno
            if (t == TipoTerreno.FLORESTA || t == TipoTerreno.MINA_OURO || t == TipoTerreno.ARBUSTO) {
                val d = abs(x - origem.x) + abs(y - origem.y)
                if (d < menor) { menor = d; melhor = Ponto(x, y) }
            }
        }
        return melhor
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        if (scaleDetector.isInProgress) { arrastandoCamera = true; return true }

        val tx = event.x; val ty = event.y
        when (event.action) {
            MotionEvent.ACTION_DOWN -> { toqueInicialX = tx; toqueInicialY = ty; arrastandoCamera = false }
            MotionEvent.ACTION_MOVE -> {
                val dx = tx - toqueInicialX; val dy = ty - toqueInicialY
                if (hypot(dx, dy) > 18f) {
                    arrastandoCamera = true
                    camX -= dx / zoom; camY -= dy / zoom
                    toqueInicialX = tx; toqueInicialY = ty
                }
            }
            MotionEvent.ACTION_UP -> {
                if (fimDeJogo != null) {
                    fimDeJogo = null; comida = 160; madeira = 200; ouro = 120
                    vidaBaseJogador = 1000; vidaBaseInimiga = 1000
                    temQuartelJogador = false; temQuartelInimigo = false
                    iniciarPartida(); return true
                }
                if (!arrastandoCamera) {
                    val mmTam = 165f; val mmX = width - mmTam - 14f; val mmY = 92f
                    if (tx in mmX..(mmX + mmTam) && ty in mmY..(mmY + mmTam)) {
                        val gx = ((tx - mmX) / mmTam) * mapa.largura
                        val gy = ((ty - mmY) / mmTam) * mapa.altura
                        val pIso = mapa.gridParaIso(gx, gy)
                        camX = pIso.x - (width / 2f) / zoom
                        camY = pIso.y - (height / 2f) / zoom
                        return true
                    }

                    if (ty > height - 118f) { tratarCliqueBotaoHUD(tx); return true }

                    val mundoIsoX = (tx / zoom) + camX
                    val mundoIsoY = (ty / zoom) + camY
                    val gridPt = mapa.isoParaGrid(mundoIsoX, mundoIsoY)
                    val gridX = gridPt.x.toInt(); val gridY = gridPt.y.toInt()

                    val tocada = unidades.firstOrNull {
                        if (!it.ehJogador) false else {
                            val pIso = mapa.gridParaIso(it.gx, it.gy)
                            hypot(pIso.x - mundoIsoX, (pIso.y - 18f) - mundoIsoY) < 55f
                        }
                    }
                    if (tocada != null) {
                        unidades.forEach { it.selecionada = false }
                        tocada.selecionada = true
                        mostrarAviso("${tocada.tipo.name} selecionado!")
                        return true
                    }

                    val selecionadas = unidades.filter { it.ehJogador && it.selecionada }
                    if (selecionadas.isNotEmpty() && gridX in 0 until mapa.largura && gridY in 0 until mapa.altura) {
                        val cel = mapa.grade[gridX][gridY]
                        val inimigoAlvo = unidades.firstOrNull {
                            if (it.ehJogador) false else {
                                val pIso = mapa.gridParaIso(it.gx, it.gy)
                                hypot(pIso.x - mundoIsoX, (pIso.y - 18f) - mundoIsoY) < 60f
                            }
                        }
                        for (u in selecionadas) {
                            val inicio = Ponto(u.gx.toInt(), u.gy.toInt())
                            u.atacandoBaseInimiga = false; u.alvoInimigo = null
                            if (inimigoAlvo != null) {
                                u.alvoInimigo = inimigoAlvo; u.estado = EstadoUnidade.ATACANDO
                                u.caminho = Pathfinder.encontrarCaminho(mapa, inicio, Ponto(gridX, gridY)).toMutableList()
                            } else if (cel.terreno == TipoTerreno.BASE_INIMIGO || cel.terreno == TipoTerreno.QUARTEL_INIMIGO) {
                                u.atacandoBaseInimiga = true; u.estado = EstadoUnidade.ATACANDO
                                u.caminho = Pathfinder.encontrarCaminho(mapa, inicio, Ponto(gridX, gridY)).toMutableList()
                            } else if (u.tipo == TipoUnidade.ALDEAO && (cel.terreno == TipoTerreno.FLORESTA || cel.terreno == TipoTerreno.MINA_OURO || cel.terreno == TipoTerreno.ARBUSTO || cel.terreno == TipoTerreno.FAZENDA)) {
                                u.alvoRecurso = Ponto(gridX, gridY); u.estado = EstadoUnidade.COLETANDO
                                u.caminho = Pathfinder.encontrarCaminho(mapa, inicio, Ponto(gridX, gridY)).toMutableList()
                            } else {
                                u.estado = EstadoUnidade.MOVENDO
                                u.caminho = Pathfinder.encontrarCaminho(mapa, inicio, Ponto(gridX, gridY)).toMutableList()
                            }
                        }
                    }
                }
            }
                    return true
    }

    private fun tratarCliqueBotaoHUD(tx: Float) {
        when ((tx / (width / 8f)).toInt()) {
            0 -> { unidades.forEach { it.selecionada = (it.ehJogador && it.tipo != TipoUnidade.ALDEAO) }; mostrarAviso("Exército selecionado!") }
            1 -> {
                val livre = unidades.firstOrNull { it.ehJogador && it.tipo == TipoUnidade.ALDEAO && it.estado == EstadoUnidade.PARADO }
                if (livre != null) {
                    unidades.forEach { it.selecionada = false }; livre.selecionada = true
                    mostrarAviso("Aldeão livre selecionado!")
                } else mostrarAviso("Nenhum aldeão parado!")
            }
            2 -> if (comida >= 50) { comida -= 50; unidades.add(Unidade(true, TipoUnidade.ALDEAO, 4.5f, 3.5f)); mostrarAviso("Novo Aldeão!") } else mostrarAviso("Precisa 50 Comida")
            3 -> if (madeira >= 60 && fazendasCriadas < 6) {
                madeira -= 60
                val fx = 1 + (fazendasCriadas % 3); val fy = 4 + (fazendasCriadas / 3); fazendasCriadas++
                mapa.grade[fx][fy].terreno = TipoTerreno.FAZENDA; mapa.grade[fx][fy].recurso = 9999
                mostrarAviso("Fazenda construída!")
            } else mostrarAviso("Precisa 60 Madeira (máx 6)")
            4 -> if (madeira >= 80 && ouro >= 40 && torres.size < 4) {
                madeira -= 80; ouro -= 40
                val txGrid = 5 + torres.size; val tyGrid = 5
                mapa.grade[txGrid][tyGrid].terreno = TipoTerreno.TORRE_JOGADOR
                torres.add(TorreDefesa(txGrid + 0.5f, tyGrid + 0.5f))
                mostrarAviso("Torre de Vigia construída!")
            } else mostrarAviso("Precisa 80M e 40O (máx 4)")
            5 -> if (!temQuartelJogador && madeira >= 100) { madeira -= 100; temQuartelJogador = true; mapa.ocuparArea(4, 1, 2, 2, TipoTerreno.QUARTEL_JOGADOR); mostrarAviso("Quartel construído!") } else mostrarAviso("Precisa 100 Madeira")
            6 -> if (temQuartelJogador && comida >= 60 && ouro >= 20) { comida -= 60; ouro -= 20; unidades.add(Unidade(true, TipoUnidade.SOLDADO, 4.5f, 4.5f)); mostrarAviso("Espadachim pronto!") } else mostrarAviso("Requer Quartel, 60C e 20O")
            7 -> if (temQuartelJogador && madeira >= 50 && ouro >= 30) { madeira -= 50; ouro -= 30; unidades.add(Unidade(true, TipoUnidade.ARQUEIRO, 4.5f, 4.5f)); mostrarAviso("Arqueiro pronto!") } else mostrarAviso("Requer Quartel, 50M e 30O")
        }
    }


    private fun mostrarAviso(texto: String) { mensagemTela = texto; timerMensagem = 2.5f }
    private fun desenharLosango(canvas: Canvas, cx: Float, cy: Float, w: Float, h: Float, cor: Int) {
        path.reset()
        path.moveTo(cx, cy); path.lineTo(cx + w / 2f, cy + h / 2f)
        path.lineTo(cx, cy + h); path.lineTo(cx - w / 2f, cy + h / 2f); path.close()
        paint.color = cor; paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
    }

    private fun desenharSpriteCentralizado(canvas: Canvas, bmp: Bitmap, cx: Float, baseY: Float, larguraAlvo: Float) {
        val escala = larguraAlvo / bmp.width
        val altAlvo = bmp.height * escala
        val dst = RectF(cx - larguraAlvo / 2f, baseY - altAlvo, cx + larguraAlvo / 2f, baseY)
        canvas.drawBitmap(bmp, null, dst, paint)
    }

    private fun desenhar() {
        val canvas = holder.lockCanvas() ?: return
        try {
            canvas.drawColor(Color.rgb(26, 48, 24))
            canvas.save()
            canvas.scale(zoom, zoom)
            canvas.translate(-camX, -camY)
            val w = mapa.tileW; val h = mapa.tileH

            for (x in 0 until mapa.largura) for (y in 0 until mapa.altura) {
                val p = mapa.gridParaIso(x.toFloat(), y.toFloat())
                val cel = mapa.grade[x][y]
                val corChao = when (cel.terreno) {
                    TipoTerreno.ESTRADA -> Color.rgb(165, 138, 95)
                    TipoTerreno.FAZENDA -> Color.rgb(135, 110, 50)
                    else -> if ((x + y) % 2 == 0) Color.rgb(86, 148, 66) else Color.rgb(79, 140, 60)
                }
                desenharLosango(canvas, p.x, p.y, w, h, corChao)

                if (cel.terreno == TipoTerreno.FAZENDA) {
                    val bmpFaz = sprites.obter("fazenda")
                    if (bmpFaz != null) desenharSpriteCentralizado(canvas, bmpFaz, p.x, p.y + h, w)
                    else {
                        paint.color = Color.rgb(105, 155, 55); paint.strokeWidth = 4f
                        for (k in -2..2) {
                            val ox = k * 11f; val oy = abs(k) * 5.5f
                            canvas.drawLine(p.x - w / 4f + ox, p.y + h / 4f + oy, p.x + ox, p.y + h / 2f + oy, paint)
                        }
                    }
                }
            

            for (soma in 0 until (mapa.largura + mapa.altura)) {
                for (x in 0 until mapa.largura) {
                    val y = soma - x
                    if (y !in 0 until mapa.altura) continue
                    val p = mapa.gridParaIso(x.toFloat(), y.toFloat())
                    val cx = p.x; val cy = p.y + h / 2f

                    when (mapa.grade[x][y].terreno) {
                        TipoTerreno.FLORESTA -> {
                            val bmp = sprites.obter("arvore")
                            if (bmp != null) desenharSpriteCentralizado(canvas, bmp, cx, cy + 16f, 115f)
                            else {
                                paint.style = Paint.Style.FILL
                                paint.color = Color.argb(65, 0, 0, 0); canvas.drawOval(cx - 10f, cy + 4f, cx + 38f, cy + 22f, paint)
                                paint.color = Color.rgb(95, 58, 28); canvas.drawRect(cx - 6f, cy - 18f, cx + 6f, cy + 12f, paint)
                                paint.color = Color.rgb(25, 92, 30); canvas.drawCircle(cx, cy - 30f, 28f, paint)
                                paint.color = Color.rgb(42, 128, 45); canvas.drawCircle(cx - 7f, cy - 36f, 18f, paint)
                            }
                        }
                        TipoTerreno.MINA_OURO -> {
                            val bmp = sprites.obter("mina_ouro")
                            if (bmp != null) desenharSpriteCentralizado(canvas, bmp, cx, cy + 16f, 110f)
                            else {
                                paint.style = Paint.Style.FILL
                                paint.color = Color.rgb(90, 92, 100); canvas.drawOval(cx - 32f, cy - 16f, cx + 32f, cy + 18f, paint)
                                paint.color = Color.rgb(255, 205, 30)
                                canvas.drawCircle(cx - 10f, cy - 4f, 10f, paint); canvas.drawCircle(cx + 10f, cy + 2f, 11f, paint)
                            }
                        }
                        TipoTerreno.ARBUSTO -> {
                            paint.style = Paint.Style.FILL
                            paint.color = Color.rgb(34, 112, 34); canvas.drawOval(cx - 26f, cy - 12f, cx + 26f, cy + 14f, paint)
                            paint.color = Color.rgb(235, 38, 48)
                            canvas.drawCircle(cx - 8f, cy - 2f, 5f, paint); canvas.drawCircle(cx + 8f, cy + 2f, 5f, paint)
                        }
                        TipoTerreno.TORRE_JOGADOR -> {
                            val bmp = sprites.obter("torre")
                            if (bmp != null) desenharSpriteCentralizado(canvas, bmp, cx, cy + 16f, 115f)
                            else {
                                paint.style = Paint.Style.FILL
                                paint.color = Color.rgb(110, 115, 125); canvas.drawRect(cx - 22f, cy - 75f, cx + 22f, cy + 12f, paint)
                                paint.color = Color.rgb(35, 110, 225); canvas.drawRect(cx - 26f, cy - 88f, cx + 26f, cy - 72f, paint)
                            }
                        }
                        else -> {}
                    }
                }
            }

            desenharPredioIso(canvas, 3f, 3f, Color.rgb(35, 110, 225), "CENTRO DA VILA", true, sprites.obter("centro_vila"))
            desenharPredioIso(canvas, (mapa.largura - 3).toFloat(), (mapa.altura - 3).toFloat(), Color.rgb(210, 45, 45), "VILA INIMIGA", true, sprites.obter("centro_vila"))
            if (temQuartelJogador) desenharPredioIso(canvas, 5f, 2f, Color.rgb(25, 85, 185), "QUARTEL", false, sprites.obter("quartel"))
            if (temQuartelInimigo) desenharPredioIso(canvas, (mapa.largura - 5).toFloat(), (mapa.altura - 3).toFloat(), Color.rgb(175, 30, 30), "QUARTEL", false, sprites.obter("quartel"))

            for (u in unidades.sortedBy { it.gx + it.gy }) {
                val p = mapa.gridParaIso(u.gx, u.gy)
                val ux = p.x; val uy = p.y
                val balanco = if (u.caminho.isNotEmpty() || u.estado == EstadoUnidade.COLETANDO || u.estado == EstadoUnidade.ATACANDO) sin(u.animacao) * 4f else 0f

                if (u.selecionada) {
                    paint.color = Color.YELLOW; paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f
                    canvas.drawOval(ux - 26f, uy - 10f, ux + 26f, uy + 14f, paint)
                }

                val nomeSprite = when (u.tipo) { TipoUnidade.ALDEAO -> "aldeao"; TipoUnidade.SOLDADO -> "soldado"; TipoUnidade.ARQUEIRO -> "arqueiro" }
                val bmp = sprites.obter(nomeSprite)
                if (bmp != null) {
                    desenharSpriteCentralizado(canvas, bmp, ux, uy + 8f + balanco, 75f)
                } else {
                    paint.style = Paint.Style.FILL; paint.color = Color.argb(75, 0, 0, 0)
                    canvas.drawOval(ux - 14f, uy - 4f, ux + 14f, uy + 8f, paint)
                    paint.color = if (u.ehJogador) Color.rgb(35, 130, 245) else Color.rgb(225, 50, 50)
                    canvas.drawRoundRect(ux - 11f, uy - 28f + balanco, ux + 11f, uy - 2f + balanco, 6f, 6f, paint)
                    paint.color = Color.rgb(245, 200, 160)
                    canvas.drawCircle(ux, uy - 36f + balanco, 9f, paint)
                }

                paint.style = Paint.Style.FILL
                val pct = u.vida.toFloat() / u.vidaMax
                paint.color = Color.RED; canvas.drawRect(ux - 18f, uy - 58f, ux + 18f, uy - 53f, paint)
                paint.color = Color.GREEN; canvas.drawRect(ux - 18f, uy - 58f, ux - 18f + (36f * pct), uy - 53f, paint)
            }

            paint.color = Color.WHITE
            for (pr in projeteis) {
                val p = mapa.gridParaIso(pr.gx, pr.gy)
                canvas.drawCircle(p.x, p.y - 22f, 4f, paint)
            }

            canvas.restore()

            paint.color = Color.argb(215, 18, 22, 28); paint.style = Paint.Style.FILL
            canvas.drawRect(0f, 0f, width.toFloat(), 82f, paint)
            paint.color = Color.WHITE; paint.textSize = 28f; paint.textAlign = Paint.Align.LEFT
            canvas.drawText("Comida: $comida   Madeira: $madeira   Ouro: $ouro", 24f, 52f, paint)
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Vila: $vidaBaseJogador  |  Inimigo: $vidaBaseInimiga", width - 205f, 52f, paint)

            val mmTam = 165f; val mmX = width - mmTam - 14f; val mmY = 92f
            paint.color = Color.argb(210, 28, 55, 24); canvas.drawRect(mmX, mmY, mmX + mmTam, mmY + mmTam, paint)
            paint.color = Color.WHITE; paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f
            canvas.drawRect(mmX, mmY, mmX + mmTam, mmY + mmTam, paint)
            paint.style = Paint.Style.FILL
            for (u in unidades) {
                paint.color = if (u.ehJogador) Color.CYAN else Color.RED
                canvas.drawCircle(mmX + (u.gx / mapa.largura) * mmTam, mmY + (u.gy / mapa.altura) * mmTam, 4f, paint)
            }

            if (timerMensagem > 0f) {
                paint.color = Color.YELLOW; paint.textSize = 30f; paint.textAlign = Paint.Align.CENTER
                canvas.drawText(mensagemTela, width / 2f, 132f, paint)
            }

            val botoes = listOf("Exército", "Aldeão Livre", "Aldeão 50C", "Fazenda 60M", "Torre 80M/40O", "Quartel 100M", "Espada 60C/20O", "Arco 50M/30O")
            val wBotao = width / 8f
            for (i in botoes.indices) {
                val bx = i * wBotao
                paint.color = Color.rgb(35, 42, 55); paint.style = Paint.Style.FILL
                canvas.drawRect(bx + 2f, height - 115f, bx + wBotao - 2f, height - 6f, paint)
                paint.color = Color.rgb(180, 155, 95); paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f
                canvas.drawRect(bx + 2f, height - 115f, bx + wBotao - 2f, height - 6f, paint)
                paint.color = Color.WHITE; paint.style = Paint.Style.FILL; paint.textSize = 19f; paint.textAlign = Paint.Align.CENTER
                canvas.drawText(botoes[i], bx + wBotao / 2f, height - 54f, paint)
            }
            

            if (fimDeJogo != null) {
                paint.color = Color.argb(210, 0, 0, 0); paint.style = Paint.Style.FILL
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                paint.color = Color.YELLOW; paint.textSize = 52f; paint.textAlign = Paint.Align.CENTER
                canvas.drawText(fimDeJogo!!, width / 2f, height / 2f - 20f, paint)
                paint.color = Color.WHITE; paint.textSize = 32f
                canvas.drawText("Toque na tela para jogar novamente", width / 2f, height / 2f + 48f, paint)
            }
        } finally {
            holder.unlockCanvasAndPost(canvas)
        }
    }

    private fun desenharPredioIso(canvas: Canvas, gx: Float, gy: Float, corTime: Int, nome: String, casteloGrande: Boolean, sprite: Bitmap?) {
        val c = mapa.gridParaIso(gx, gy)
        val alt = if (casteloGrande) 78f else 56f
        val larg = if (casteloGrande) 115f else 90f

        if (sprite != null) {
            desenharSpriteCentralizado(canvas, sprite, c.x, c.y + 45f, larg * 2.2f)
            paint.color = Color.WHITE; paint.textSize = 22f; paint.textAlign = Paint.Align.CENTER
            canvas.drawText(nome, c.x, c.y - alt - 50f, paint)
            return
        }

        paint.style = Paint.Style.FILL
        paint.color = Color.argb(75, 0, 0, 0)
        canvas.drawOval(c.x - larg, c.y - 25f, c.x + larg + 25f, c.y + 45f, paint)

        path.reset()
        path.moveTo(c.x - larg, c.y); path.lineTo(c.x, c.y + 45f)
        path.lineTo(c.x, c.y + 45f - alt); path.lineTo(c.x - larg, c.y - alt); path.close()
        paint.color = Color.rgb(155, 130, 95); canvas.drawPath(path, paint)

        path.reset()
        path.moveTo(c.x, c.y + 45f); path.lineTo(c.x + larg, c.y)
        path.lineTo(c.x + larg, c.y - alt); path.lineTo(c.x, c.y + 45f - alt); path.close()
        paint.color = Color.rgb(115, 92, 65); canvas.drawPath(path, paint)

        path.reset()
        path.moveTo(c.x, c.y - alt - 45f)
        path.lineTo(c.x + larg + 12f, c.y - alt + 5f)
        path.lineTo(c.x, c.y + 52f - alt)
        path.lineTo(c.x - larg - 12f, c.y - alt + 5f); path.close()
        paint.color = corTime; canvas.drawPath(path, paint)

        if (casteloGrande) {
            path.reset()
            path.moveTo(c.x, c.y - alt - 82f)
            path.lineTo(c.x + 65f, c.y - alt - 42f)
            path.lineTo(c.x, c.y - alt - 15f)
            path.lineTo(c.x - 65f, c.y - alt - 42f); path.close()
            paint.color = Color.rgb(75, 55, 42); canvas.drawPath(path, paint)
        }

        paint.color = Color.WHITE; paint.textSize = 22f; paint.textAlign = Paint.Align.CENTER
        canvas.drawText(nome, c.x, c.y - alt - 50f, paint)
    }
        }
}
