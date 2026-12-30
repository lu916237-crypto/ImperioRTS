package com.seuapp.imperio

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.util.PriorityQueue
import kotlin.math.*

enum class TipoTerreno(val caminhavel: Boolean, val cor: Int) {
    GRAMA(true, Color.rgb(65, 130, 55)),
    FLORESTA(false, Color.rgb(25, 80, 25)),
    MINA_OURO(false, Color.rgb(230, 185, 30)),
    ARBUSTO(false, Color.rgb(180, 45, 55)),
    BASE_JOGADOR(false, Color.rgb(30, 100, 220)),
    BASE_INIMIGO(false, Color.rgb(200, 40, 40)),
    QUARTEL_JOGADOR(false, Color.rgb(20, 70, 160)),
    QUARTEL_INIMIGO(false, Color.rgb(150, 25, 25))
}

data class Celula(val x: Int, val y: Int, var terreno: TipoTerreno = TipoTerreno.GRAMA, var recurso: Int = 0)

class MapaGrid(val largura: Int = 26, val altura: Int = 26, val tamanhoCelula: Float = 90f) {
    val grade = Array(largura) { x -> Array(altura) { y -> Celula(x, y) } }

    init { gerarMapa() }

    private fun gerarMapa() {
        for (x in 0 until largura) {
            for (y in 0 until altura) {
                if ((x > 5 || y > 5) && (x < largura - 6 || y < altura - 6)) {
                    when (val r = (0..100).random()) {
                        in 0..10 -> { grade[x][y].terreno = TipoTerreno.FLORESTA; grade[x][y].recurso = 150 }
                        in 11..14 -> { grade[x][y].terreno = TipoTerreno.MINA_OURO; grade[x][y].recurso = 300 }
                        in 15..19 -> { grade[x][y].terreno = TipoTerreno.ARBUSTO; grade[x][y].recurso = 120 }
                    }
                }
            }
        }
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

class Unidade(val ehJogador: Boolean, val tipo: TipoUnidade, var posX: Float, var posY: Float) {
    var vidaMax: Int = when (tipo) { TipoUnidade.ALDEAO -> 40; TipoUnidade.SOLDADO -> 100; TipoUnidade.ARQUEIRO -> 65 }
    var vida: Int = vidaMax
    val dano: Int = when (tipo) { TipoUnidade.ALDEAO -> 4; TipoUnidade.SOLDADO -> 16; TipoUnidade.ARQUEIRO -> 13 }
    val alcance: Float = if (tipo == TipoUnidade.ARQUEIRO) 360f else 110f
    val velocidade: Float = if (tipo == TipoUnidade.ALDEAO) 170f else 190f

    var selecionada = false
    var estado = EstadoUnidade.PARADO
    var caminho: MutableList<Ponto> = mutableListOf()
    var alvoRecurso: Ponto? = null
    var tipoCarregado: TipoTerreno? = null
    var cargaAtual = 0
    var timerAcao = 0f
    var alvoInimigo: Unidade? = null
    var atacandoBaseInimiga = false
}

class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {
    private var thread: Thread? = null
    @Volatile private var rodando = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mapa = MapaGrid(26, 26, 90f)
    private val unidades = mutableListOf<Unidade>()

    private var comida = 150; private var madeira = 150; private var ouro = 100
    private var vidaBaseJogador = 1000; private var temQuartelJogador = false

    private var comidaIA = 150; private var madeiraIA = 150; private var ouroIA = 100
    private var vidaBaseInimiga = 1000; private var temQuartelInimigo = false
    private var timerIA = 0f

    private var camX = 0f; private var camY = 0f
    private var toqueInicialX = 0f; private var toqueInicialY = 0f
    private var arrastandoCamera = false
    private var mensagemTela = "Toque em uma unidade para selecionar!"
    private var timerMensagem = 4f
    private var fimDeJogo: String? = null

    init { holder.addCallback(this); iniciarPartida() }

    private fun iniciarPartida() {
        unidades.clear()
        unidades.add(Unidade(true, TipoUnidade.ALDEAO, 4.5f * mapa.tamanhoCelula, 2.5f * mapa.tamanhoCelula))
        unidades.add(Unidade(true, TipoUnidade.ALDEAO, 4.5f * mapa.tamanhoCelula, 3.5f * mapa.tamanhoCelula))
        unidades.add(Unidade(true, TipoUnidade.SOLDADO, 2.5f * mapa.tamanhoCelula, 4.5f * mapa.tamanhoCelula))

        val fimX = (mapa.largura - 5) * mapa.tamanhoCelula
        val fimY = (mapa.altura - 5) * mapa.tamanhoCelula
        unidades.add(Unidade(false, TipoUnidade.ALDEAO, fimX, fimY))
        unidades.add(Unidade(false, TipoUnidade.ALDEAO, fimX + 90f, fimY))
        unidades.add(Unidade(false, TipoUnidade.SOLDADO, fimX, fimY + 90f))
    }

    fun retomar() { rodando = true; thread = Thread(this); thread?.start() }
    fun pausar() { rodando = false; thread?.join() }
    override fun surfaceCreated(holder: SurfaceHolder) {}
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) { pausar() }

    override fun run() {
        var ultimoTempo = System.nanoTime()
        while (rodando) {
            val agora = System.nanoTime()
            val dt = ((agora - ultimoTempo) / 1_000_000_000.0).toFloat().coerceAtMost(0.05f)
            ultimoTempo = agora
            if (fimDeJogo == null) atualizar(dt)
            desenhar()
        }
    }
    private fun atualizar(dt: Float) {
        if (timerMensagem > 0f) timerMensagem -= dt
        timerIA += dt
        if (timerIA >= 3.5f) { timerIA = 0f; executarTurnoIA() }

        val mortos = mutableListOf<Unidade>()
        for (u in unidades) {
            if (u.vida <= 0) { mortos.add(u); continue }

            if (u.caminho.isNotEmpty()) {
                val alvoPonto = u.caminho.first()
                val alvoPx = (alvoPonto.x + 0.5f) * mapa.tamanhoCelula
                val alvoPy = (alvoPonto.y + 0.5f) * mapa.tamanhoCelula
                val dx = alvoPx - u.posX; val dy = alvoPy - u.posY
                val dist = hypot(dx, dy)
                if (dist < 10f) {
                    u.posX = alvoPx; u.posY = alvoPy; u.caminho.removeAt(0)
                } else {
                    u.posX += (dx / dist) * u.velocidade * dt
                    u.posY += (dy / dist) * u.velocidade * dt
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
                        if (u.timerAcao >= 1.8f) {
                            u.timerAcao = 0f
                            val extraido = min(15, cel.recurso)
                            cel.recurso -= extraido; u.cargaAtual += extraido; u.tipoCarregado = cel.terreno
                            if (cel.recurso <= 0) cel.terreno = TipoTerreno.GRAMA
                            u.estado = EstadoUnidade.ENTREGANDO
                            val baseDestino = if (u.ehJogador) Ponto(2, 2) else Ponto(mapa.largura - 4, mapa.altura - 4)
                            val atualGrid = Ponto((u.posX / mapa.tamanhoCelula).toInt(), (u.posY / mapa.tamanhoCelula).toInt())
                            u.caminho = Pathfinder.encontrarCaminho(mapa, atualGrid, baseDestino).toMutableList()
                        }
                    } else u.estado = EstadoUnidade.PARADO
                }
                EstadoUnidade.ENTREGANDO -> {
                    if (u.ehJogador) {
                        when (u.tipoCarregado) {
                            TipoTerreno.FLORESTA -> madeira += u.cargaAtual
                            TipoTerreno.MINA_OURO -> ouro += u.cargaAtual
                            TipoTerreno.ARBUSTO -> comida += u.cargaAtual
                            else -> {}
                        }
                    } else {
                        when (u.tipoCarregado) {
                            TipoTerreno.FLORESTA -> madeiraIA += u.cargaAtual
                            TipoTerreno.MINA_OURO -> ouroIA += u.cargaAtual
                            TipoTerreno.ARBUSTO -> comidaIA += u.cargaAtual
                            else -> {}
                        }
                    }
                    u.cargaAtual = 0
                    val recPos = u.alvoRecurso
                    if (recPos != null && mapa.grade[recPos.x][recPos.y].recurso > 0) {
                        u.estado = EstadoUnidade.COLETANDO
                        val atualGrid = Ponto((u.posX / mapa.tamanhoCelula).toInt(), (u.posY / mapa.tamanhoCelula).toInt())
                        u.caminho = Pathfinder.encontrarCaminho(mapa, atualGrid, recPos).toMutableList()
                    } else u.estado = EstadoUnidade.PARADO
                }
                EstadoUnidade.ATACANDO -> {
                    u.timerAcao += dt
                    val inimigo = u.alvoInimigo
                    if (inimigo != null && inimigo.vida > 0) {
                        val d = hypot(inimigo.posX - u.posX, inimigo.posY - u.posY)
                        if (d <= u.alcance) {
                            if (u.timerAcao >= 1.1f) { u.timerAcao = 0f; inimigo.vida -= u.dano }
                        } else {
                            val atualGrid = Ponto((u.posX / mapa.tamanhoCelula).toInt(), (u.posY / mapa.tamanhoCelula).toInt())
                            val alvoGrid = Ponto((inimigo.posX / mapa.tamanhoCelula).toInt(), (inimigo.posY / mapa.tamanhoCelula).toInt())
                            u.caminho = Pathfinder.encontrarCaminho(mapa, atualGrid, alvoGrid).toMutableList()
                        }
                    } else if (u.atacandoBaseInimiga) {
                        if (u.timerAcao >= 1.1f) {
                            u.timerAcao = 0f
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
                            it.ehJogador != u.ehJogador && it.vida > 0 && hypot(it.posX - u.posX, it.posY - u.posY) <= u.alcance + 120f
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
            val inicio = Ponto((a.posX / mapa.tamanhoCelula).toInt(), (a.posY / mapa.tamanhoCelula).toInt())
            val rec = encontrarRecursoMaisProximo(inicio)
            if (rec != null) {
                a.alvoRecurso = rec; a.estado = EstadoUnidade.COLETANDO
                a.caminho = Pathfinder.encontrarCaminho(mapa, inicio, rec).toMutableList()
            }
        }
        if (aldeoesIA.size < 5 && comidaIA >= 50) {
            comidaIA -= 50
            unidades.add(Unidade(false, TipoUnidade.ALDEAO, (mapa.largura - 5) * mapa.tamanhoCelula, (mapa.altura - 5) * mapa.tamanhoCelula))
        }
        if (!temQuartelInimigo && madeiraIA >= 100) {
            madeiraIA -= 100; temQuartelInimigo = true
            mapa.ocuparArea(mapa.largura - 6, mapa.altura - 4, 2, 2, TipoTerreno.QUARTEL_INIMIGO)
        }
        if (temQuartelInimigo && comidaIA >= 60 && ouroIA >= 20) {
            comidaIA -= 60; ouroIA -= 20
            val tipo = if ((0..1).random() == 0) TipoUnidade.SOLDADO else TipoUnidade.ARQUEIRO
            unidades.add(Unidade(false, tipo, (mapa.largura - 6) * mapa.tamanhoCelula, (mapa.altura - 5) * mapa.tamanhoCelula))
        }
        if (soldadosIA.size >= 4) {
            for (s in soldadosIA.filter { it.estado == EstadoUnidade.PARADO }) {
                s.atacandoBaseInimiga = true; s.estado = EstadoUnidade.ATACANDO
                val inicio = Ponto((s.posX / mapa.tamanhoCelula).toInt(), (s.posY / mapa.tamanhoCelula).toInt())
                s.caminho = Pathfinder.encontrarCaminho(mapa, inicio, Ponto(2, 2)).toMutableList()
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
        val tx = event.x; val ty = event.y
        when (event.action) {
            MotionEvent.ACTION_DOWN -> { toqueInicialX = tx; toqueInicialY = ty; arrastandoCamera = false }
            MotionEvent.ACTION_MOVE -> {
                val dx = tx - toqueInicialX; val dy = ty - toqueInicialY
                if (hypot(dx, dy) > 20f) {
                    arrastandoCamera = true
                    camX = (camX - dx).coerceIn(0f, (mapa.largura * mapa.tamanhoCelula - width).coerceAtLeast(0f))
                    camY = (camY - dy).coerceIn(0f, (mapa.altura * mapa.tamanhoCelula - height).coerceAtLeast(0f))
                    toqueInicialX = tx; toqueInicialY = ty
                }
            }
            MotionEvent.ACTION_UP -> {
                if (fimDeJogo != null) {
                    fimDeJogo = null; comida = 150; madeira = 150; ouro = 100
                    vidaBaseJogador = 1000; vidaBaseInimiga = 1000
                    temQuartelJogador = false; temQuartelInimigo = false
                    iniciarPartida(); return true
                }
                if (!arrastandoCamera) {
                    if (ty > height - 130f) { tratarCliqueBotaoHUD(tx); return true }
                    val mundoX = tx + camX; val mundoY = ty + camY
                    val gridX = (mundoX / mapa.tamanhoCelula).toInt()
                    val gridY = (mundoY / mapa.tamanhoCelula).toInt()

                    val tocada = unidades.firstOrNull { it.ehJogador && hypot(it.posX - mundoX, it.posY - mundoY) < 55f }
                    if (tocada != null) {
                        unidades.forEach { it.selecionada = false }
                        tocada.selecionada = true
                                              mostrarAviso("${tocada.tipo.name} selecionado!")
                        return true
                    }

                    val selecionadas = unidades.filter { it.ehJogador && it.selecionada }
                    if (selecionadas.isNotEmpty() && gridX in 0 until mapa.largura && gridY in 0 until mapa.altura) {
                        val cel = mapa.grade[gridX][gridY]
                        val inimigoAlvo = unidades.firstOrNull { !it.ehJogador && hypot(it.posX - mundoX, it.posY - mundoY) < 60f }
                        for (u in selecionadas) {
                            val inicio = Ponto((u.posX / mapa.tamanhoCelula).toInt(), (u.posY / mapa.tamanhoCelula).toInt())
                            u.atacandoBaseInimiga = false; u.alvoInimigo = null
                            if (inimigoAlvo != null) {
                                u.alvoInimigo = inimigoAlvo; u.estado = EstadoUnidade.ATACANDO
                                u.caminho = Pathfinder.encontrarCaminho(mapa, inicio, Ponto(gridX, gridY)).toMutableList()
                            } else if (cel.terreno == TipoTerreno.BASE_INIMIGO || cel.terreno == TipoTerreno.QUARTEL_INIMIGO) {
                                u.atacandoBaseInimiga = true; u.estado = EstadoUnidade.ATACANDO
                                u.caminho = Pathfinder.encontrarCaminho(mapa, inicio, Ponto(gridX, gridY)).toMutableList()
                            } else if (u.tipo == TipoUnidade.ALDEAO && (cel.terreno == TipoTerreno.FLORESTA || cel.terreno == TipoTerreno.MINA_OURO || cel.terreno == TipoTerreno.ARBUSTO)) {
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
        }
        return true
    }

    private fun tratarCliqueBotaoHUD(tx: Float) {
        when ((tx / (width / 5f)).toInt()) {
            0 -> { unidades.forEach { it.selecionada = (it.ehJogador && it.tipo != TipoUnidade.ALDEAO) }; mostrarAviso("Exército selecionado!") }
            1 -> if (comida >= 50) { comida -= 50; unidades.add(Unidade(true, TipoUnidade.ALDEAO, 4.5f * mapa.tamanhoCelula, 3.5f * mapa.tamanhoCelula)); mostrarAviso("Novo Aldeão!") } else mostrarAviso("Precisa 50 Comida")
            2 -> if (!temQuartelJogador && madeira >= 100) { madeira -= 100; temQuartelJogador = true; mapa.ocuparArea(4, 1, 2, 2, TipoTerreno.QUARTEL_JOGADOR); mostrarAviso("Quartel construído!") } else mostrarAviso("Precisa 100 Madeira")
            3 -> if (temQuartelJogador && comida >= 60 && ouro >= 20) { comida -= 60; ouro -= 20; unidades.add(Unidade(true, TipoUnidade.SOLDADO, 4.5f * mapa.tamanhoCelula, 4.5f * mapa.tamanhoCelula)); mostrarAviso("Espadachim pronto!") } else mostrarAviso("Requer Quartel, 60C e 20O")
            4 -> if (temQuartelJogador && madeira >= 50 && ouro >= 30) { madeira -= 50; ouro -= 30; unidades.add(Unidade(true, TipoUnidade.ARQUEIRO, 4.5f * mapa.tamanhoCelula, 4.5f * mapa.tamanhoCelula)); mostrarAviso("Arqueiro pronto!") } else mostrarAviso("Requer Quartel, 50M e 30O")
        }
    }

    private fun mostrarAviso(texto: String) { mensagemTela = texto; timerMensagem = 2.5f }

    private fun desenhar() {
        val canvas = holder.lockCanvas() ?: return
        try {
            canvas.drawColor(Color.BLACK)
            canvas.save()
            canvas.translate(-camX, -camY)

            for (x in 0 until mapa.largura) for (y in 0 until mapa.altura) {
                val cel = mapa.grade[x][y]
                val l = x * mapa.tamanhoCelula; val t = y * mapa.tamanhoCelula
                paint.color = cel.terreno.cor; paint.style = Paint.Style.FILL
                canvas.drawRect(l, t, l + mapa.tamanhoCelula, t + mapa.tamanhoCelula, paint)
                paint.color = Color.argb(35, 0, 0, 0); paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f
                canvas.drawRect(l, t, l + mapa.tamanhoCelula, t + mapa.tamanhoCelula, paint)
            }

            for (u in unidades) {
                if (u.selecionada) {
                    paint.color = Color.YELLOW; paint.style = Paint.Style.STROKE; paint.strokeWidth = 5f
                    canvas.drawCircle(u.posX, u.posY, 34f, paint)
                }
                paint.style = Paint.Style.FILL
                paint.color = if (u.ehJogador) Color.CYAN else Color.MAGENTA
                canvas.drawCircle(u.posX, u.posY, 26f, paint)

                paint.color = Color.BLACK; paint.textSize = 26f; paint.textAlign = Paint.Align.CENTER
                val letra = when (u.tipo) { TipoUnidade.ALDEAO -> "A"; TipoUnidade.SOLDADO -> "S"; TipoUnidade.ARQUEIRO -> "R" }
                canvas.drawText(letra, u.posX, u.posY + 9f, paint)

                val pct = u.vida.toFloat() / u.vidaMax
                paint.color = Color.RED; canvas.drawRect(u.posX - 25f, u.posY - 38f, u.posX + 25f, u.posY - 31f, paint)
                paint.color = Color.GREEN; canvas.drawRect(u.posX - 25f, u.posY - 38f, u.posX - 25f + (50f * pct), u.posY - 31f, paint)
            }

            canvas.restore()

            paint.color = Color.argb(200, 15, 20, 30); paint.style = Paint.Style.FILL
            canvas.drawRect(0f, 0f, width.toFloat(), 85f, paint)
            paint.color = Color.WHITE; paint.textSize = 32f; paint.textAlign = Paint.Align.LEFT
            canvas.drawText("Comida: $comida   Madeira: $madeira   Ouro: $ouro", 30f, 54f, paint)
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText("Sua Base: $vidaBaseJogador  |  Inimigo: $vidaBaseInimiga", width - 30f, 54f, paint)

            if (timerMensagem > 0f) {
                paint.color = Color.YELLOW; paint.textSize = 34f; paint.textAlign = Paint.Align.CENTER
                canvas.drawText(mensagemTela, width / 2f, 140f, paint)
            }

            val botoes = listOf("Exército", "Aldeão (50C)", "Quartel (100M)", "Espada (60C 20O)", "Arco (50M 30O)")
            val wBotao = width / 5f
            for (i in botoes.indices) {
                val bx = i * wBotao
                paint.color = Color.rgb(35, 45, 65); paint.style = Paint.Style.FILL
                canvas.drawRect(bx + 4f, height - 125f, bx + wBotao - 4f, height - 8f, paint)
                paint.color = Color.WHITE; paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f
                canvas.drawRect(bx + 4f, height - 125f, bx + wBotao - 4f, height - 8f, paint)
                paint.style = Paint.Style.FILL; paint.textSize = 26f; paint.textAlign = Paint.Align.CENTER
                canvas.drawText(botoes[i], bx + wBotao / 2f, height - 58f, paint)
            }

            if (fimDeJogo != null) {
                paint.color = Color.argb(210, 0, 0, 0); paint.style = Paint.Style.FILL
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                paint.color = Color.YELLOW; paint.textSize = 54f; paint.textAlign = Paint.Align.CENTER
                canvas.drawText(fimDeJogo!!, width / 2f, height / 2f - 20f, paint)
                paint.color = Color.WHITE; paint.textSize = 34f
                canvas.drawText("Toque na tela para jogar novamente", width / 2f, height / 2f + 50f, paint)
            }
        } finally {
            holder.unlockCanvasAndPost(canvas)
        }
    }
}

